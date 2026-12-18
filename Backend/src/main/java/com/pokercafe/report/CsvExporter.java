package com.pokercafe.report;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.*;

public final class CsvExporter {
    private static final byte[] UTF8_BOM = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private CsvExporter() {}

    public static String safeCell(Object raw) {
        if (raw == null) {
            return "";
        }
        String text = String.valueOf(raw);
        if (!text.isEmpty()) {
            String trimmed = text.stripLeading();
            if (!trimmed.isEmpty()) {
                char first = trimmed.charAt(0);
                if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                    // Only allow numeric negative values like -500 without prefixing, escape formula expressions or leading -text
                    boolean pureSignedNumber = (first == '-' && trimmed.matches("-[0-9]+(\\.[0-9]+)?"));
                    if (!pureSignedNumber) {
                        text = "'" + text;
                    }
                }
            }
        }
        boolean needsQuote = text.indexOf(',') >= 0 || text.indexOf('"') >= 0
                || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0;
        if (!needsQuote) {
            return text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    public static byte[] buildCsv(List<String> headers, List<List<Object>> rows) {
        StringBuilder sb = new StringBuilder(1024);
        appendRow(sb, headers.stream().map(h -> (Object) h).toList());
        for (List<Object> row : rows) {
            appendRow(sb, row);
        }
        byte[] content = sb.toString().getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[UTF8_BOM.length + content.length];
        System.arraycopy(UTF8_BOM, 0, out, 0, UTF8_BOM.length);
        System.arraycopy(content, 0, out, UTF8_BOM.length, content.length);
        return out;
    }

    private static void appendRow(StringBuilder sb, List<Object> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(safeCell(cells.get(i)));
        }
        sb.append("\r\n");
    }

    public static ResponseEntity<byte[]> csvResponse(String filename, List<String> headers, List<List<Object>> rows) {
        String sanitized = filename.replaceAll("[^A-Za-z0-9._-]", "_");
        HttpHeaders httpHeaders = new HttpHeaders();
        httpHeaders.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
        httpHeaders.setContentDisposition(ContentDisposition.attachment().filename(sanitized).build());
        return ResponseEntity.ok().headers(httpHeaders).body(buildCsv(headers, rows));
    }
}
