package com.pokercafe.report;

import com.pokercafe.common.BusinessException;
import com.pokercafe.common.CoreQueries;
import com.pokercafe.report.ReportModels.*;
import com.pokercafe.report.ReportQuerySupport.DateWindow;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ProductAndInventoryReportService {
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final Clock clock;

    public record ProductSalesReportResponse(
            LocalDate fromDate, LocalDate toDate, String timezone,
            long totalNetRevenue, long totalQuantitySold,
            CoreQueries.Page<ProductSalesRow> products) {}

    public ProductAndInventoryReportService(JdbcTemplate db, CoreQueries queries, Clock clock) {
        this.db = db;
        this.queries = queries;
        this.clock = clock;
    }

    public ProductSalesReportResponse productReport(int page, int size, String sort,
            LocalDate fromDate, LocalDate toDate, String category, String q) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("Invalid page or size");
        }
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 7);
        String orderClause = resolveProductSort(sort);
        var args = new ArrayList<Object>();
        args.add(w.fromTs());
        args.add(w.toTs());
        String productFilter = CoreQueries.filter(args, "pr.category = ?", category)
                + CoreQueries.filter(args, "strpos(lower(pr.code||' '||fi.product_name), lower(?)) > 0", q);

        String cte = """
                WITH eligible_orders AS (
                    SELECT o.id, o.subtotal, o.total
                    FROM orders o
                    JOIN payments p ON p.order_id = o.id
                    WHERE %s
                      AND (%s) >= ? AND (%s) < ?
                ),
                %s,
                grouped_products AS (
                    SELECT fi.product_id,
                           pr.code AS product_code,
                           MAX(fi.product_name) AS product_name,
                           pr.category AS category_code,
                           c.name AS category_name,
                           COUNT(DISTINCT fi.order_id)::bigint AS order_count,
                           COALESCE(SUM(fi.quantity), 0)::bigint AS quantity_sold,
                           COALESCE(SUM(fi.gross_line), 0)::bigint AS gross_sales,
                           COALESCE(SUM(fi.gross_line - fi.net_line), 0)::bigint AS discount_allocated,
                           COALESCE(SUM(fi.net_line), 0)::bigint AS net_revenue
                    FROM final_items fi
                    JOIN products pr ON pr.id = fi.product_id
                    JOIN categories c ON c.code = pr.category
                    WHERE true %s
                    GROUP BY fi.product_id, pr.code, pr.category, c.name
                ),
                ranked_products AS (
                    SELECT ROW_NUMBER() OVER (ORDER BY %s, gp.product_code ASC)::int AS rank,
                           gp.*
                    FROM grouped_products gp
                )
                """.formatted(
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.EFFECTIVE_PAID_AT, ReportQuerySupport.EFFECTIVE_PAID_AT,
                ReportQuerySupport.ALLOCATED_ITEMS_SUBQUERY,
                productFilter, orderClause);

        long[] totals = db.queryForObject(cte + """
                SELECT COUNT(*)::bigint AS total_rows,
                       COALESCE(SUM(net_revenue), 0)::bigint AS total_net,
                       COALESCE(SUM(quantity_sold), 0)::bigint AS total_qty
                FROM ranked_products
                """, (rs, n) -> new long[]{
                rs.getLong("total_rows"), rs.getLong("total_net"), rs.getLong("total_qty")}, args.toArray());

        long totalRows = totals != null ? totals[0] : 0L;
        long totalNet = totals != null ? totals[1] : 0L;
        long totalQty = totals != null ? totals[2] : 0L;

        var pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<ProductSalesRow> rows = db.query(cte + """
                SELECT rank, product_id, product_code, product_name, category_code, category_name,
                       order_count, quantity_sold, gross_sales, discount_allocated, net_revenue
                FROM ranked_products
                ORDER BY rank ASC
                LIMIT ? OFFSET ?
                """, (rs, n) -> mapProductRow(rs, totalNet), pageArgs.toArray());

        return new ProductSalesReportResponse(w.fromDate(), w.toDate(), ReportQuerySupport.CLUB_ZONE_ID,
                totalNet, totalQty, new CoreQueries.Page<>(rows, page, size, totalRows));
    }

    public List<ProductSalesRow> topSelling(LocalDate fromDate, LocalDate toDate, String sortBy,
            int limit, String category) {
        if (limit < 1 || limit > 50) {
            throw new BusinessException("limit must be between 1 and 50");
        }
        String sortParam = "quantity".equalsIgnoreCase(sortBy) ? "quantitySold,desc" : "netRevenue,desc";
        return productReport(0, limit, sortParam, fromDate, toDate, category, null).products().items();
    }

    public ResponseEntity<byte[]> exportProductsCsv(LocalDate fromDate, LocalDate toDate, String category, String q) {
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 7);
        var args = new ArrayList<Object>();
        args.add(w.fromTs());
        args.add(w.toTs());
        String productFilter = CoreQueries.filter(args, "pr.category = ?", category)
                + CoreQueries.filter(args, "strpos(lower(pr.code||' '||fi.product_name), lower(?)) > 0", q);
        args.add(ReportQuerySupport.MAX_EXPORT_ROWS + 1);

        String sql = """
                WITH eligible_orders AS (
                    SELECT o.id, o.subtotal, o.total
                    FROM orders o
                    JOIN payments p ON p.order_id = o.id
                    WHERE %s
                      AND (%s) >= ? AND (%s) < ?
                ),
                %s
                SELECT ROW_NUMBER() OVER (ORDER BY COALESCE(SUM(fi.net_line), 0) DESC, pr.code ASC)::int AS rank,
                       pr.code AS product_code,
                       MAX(fi.product_name) AS product_name,
                       pr.category AS category_code,
                       c.name AS category_name,
                       COUNT(DISTINCT fi.order_id)::bigint AS order_count,
                       COALESCE(SUM(fi.quantity), 0)::bigint AS quantity_sold,
                       COALESCE(SUM(fi.gross_line), 0)::bigint AS gross_sales,
                       COALESCE(SUM(fi.gross_line - fi.net_line), 0)::bigint AS discount_allocated,
                       COALESCE(SUM(fi.net_line), 0)::bigint AS net_revenue
                FROM final_items fi
                JOIN products pr ON pr.id = fi.product_id
                JOIN categories c ON c.code = pr.category
                WHERE true %s
                GROUP BY fi.product_id, pr.code, pr.category, c.name
                ORDER BY net_revenue DESC, pr.code ASC
                LIMIT ?
                """.formatted(
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.EFFECTIVE_PAID_AT, ReportQuerySupport.EFFECTIVE_PAID_AT,
                ReportQuerySupport.ALLOCATED_ITEMS_SUBQUERY,
                productFilter);

        List<List<Object>> rows = db.query(sql, (rs, n) -> List.<Object>of(
                rs.getInt("rank"),
                rs.getString("product_code"),
                rs.getString("product_name"),
                rs.getString("category_name"),
                rs.getLong("order_count"),
                rs.getLong("quantity_sold"),
                rs.getLong("gross_sales"),
                rs.getLong("discount_allocated"),
                rs.getLong("net_revenue")), args.toArray());

        if (rows.size() > ReportQuerySupport.MAX_EXPORT_ROWS) {
            throw new BusinessException("Product export exceeds limit of " + ReportQuerySupport.MAX_EXPORT_ROWS + " rows");
        }
        List<String> headers = List.of(
                "Rank", "Product Code", "Product Name", "Category", "Paid Orders",
                "Quantity Sold", "Gross Sales (VND)", "Allocated Discount (VND)", "Net Revenue (VND)");
        return CsvExporter.csvResponse(String.format("products-report_%s_%s.csv", w.fromDate(), w.toDate()), headers, rows);
    }

    public InventoryReport inventoryReport(int page, int size, String sort, LocalDate fromDate, LocalDate toDate,
            String category, String q, String stockStatus, Integer lowStockThreshold) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("Invalid page or size");
        }
        return inventoryReportPage(page, size, sort, fromDate, toDate, category, q, stockStatus, lowStockThreshold);
    }

    private InventoryReport inventoryReportPage(int page, int size, String sort,
            LocalDate fromDate, LocalDate toDate, String category, String q, String stockStatus, Integer lowStockThreshold) {
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 30);
        int threshold = ReportQuerySupport.validateLowStockThreshold(lowStockThreshold);
        String cleanStockStatus = validateStockStatus(stockStatus);
        String orderClause = resolveInventorySort(sort);

        InventoryReportSummary summary = db.queryForObject("""
                WITH prod_stats AS (
                    SELECT COUNT(*)::bigint AS total_products,
                           COUNT(*) FILTER (WHERE stock IS NOT NULL)::bigint AS tracked_products,
                           COUNT(*) FILTER (WHERE stock IS NULL)::bigint AS untracked_products,
                           COUNT(*) FILTER (WHERE stock IS NOT NULL AND stock = 0)::bigint AS out_of_stock,
                           COUNT(*) FILTER (WHERE stock IS NOT NULL AND stock > 0 AND stock <= ?)::bigint AS low_stock
                    FROM products
                ),
                tx_stats AS (
                    SELECT COALESCE(SUM(quantity_delta) FILTER (WHERE operation = 'RECEIPT'), 0)::bigint AS received_total,
                           COALESCE(SUM(-quantity_delta) FILTER (WHERE operation = 'POS_SALE'), 0)::bigint AS pos_sales_total,
                           COALESCE(SUM(quantity_delta) FILTER (WHERE operation = 'ADJUSTMENT'), 0)::bigint AS adjustment_net
                    FROM inventory_transactions
                    WHERE created_at >= ? AND created_at < ?
                )
                SELECT p.*, t.* FROM prod_stats p, tx_stats t
                """, (rs, n) -> new InventoryReportSummary(
                rs.getLong("total_products"), rs.getLong("tracked_products"), rs.getLong("untracked_products"),
                rs.getLong("out_of_stock"), rs.getLong("low_stock"), threshold,
                rs.getLong("received_total"), rs.getLong("pos_sales_total"), rs.getLong("adjustment_net")),
                threshold, w.fromTs(), w.toTs());

        var args = new ArrayList<Object>();
        args.add(threshold);
        args.add(w.fromTs());
        args.add(w.toTs());
        String innerFilter = CoreQueries.filter(args, "p.category = ?", category)
                + CoreQueries.filter(args, "strpos(lower(p.code||' '||p.name), lower(?)) > 0", q);
        String outerFilter = CoreQueries.filter(args, "inv.stock_status = ?", cleanStockStatus);

        String cte = """
                WITH inv AS (
                    SELECT p.id AS product_id,
                           p.code AS product_code,
                           p.name AS product_name,
                           p.category AS category_code,
                           c.name AS category_name,
                           (p.stock IS NOT NULL) AS track_inventory,
                           p.stock AS current_stock,
                           CASE
                               WHEN p.stock IS NULL THEN 'UNTRACKED'
                               WHEN p.stock = 0 THEN 'OUT_OF_STOCK'
                               WHEN p.stock <= ? THEN 'LOW_STOCK'
                               ELSE 'IN_STOCK'
                           END AS stock_status,
                           COALESCE(SUM(it.quantity_delta) FILTER (WHERE it.operation = 'RECEIPT'), 0)::bigint AS period_received,
                           COALESCE(SUM(-it.quantity_delta) FILTER (WHERE it.operation = 'POS_SALE'), 0)::bigint AS period_pos_sales,
                           COALESCE(SUM(it.quantity_delta) FILTER (WHERE it.operation = 'ADJUSTMENT'), 0)::bigint AS period_adjustments
                    FROM products p
                    JOIN categories c ON c.code = p.category
                    LEFT JOIN inventory_transactions it ON it.product_id = p.id AND it.created_at >= ? AND it.created_at < ?
                    WHERE true %s
                    GROUP BY p.id, p.code, p.name, p.category, c.name, p.stock
                )
                """.formatted(innerFilter);

        long total = db.queryForObject(cte + "SELECT COUNT(*) FROM inv WHERE true " + outerFilter,
                Long.class, args.toArray());
        var pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<InventoryStockRow> rows = db.query(cte + """
                SELECT product_id, product_code, product_name, category_code, category_name,
                       track_inventory, current_stock, stock_status,
                       period_received, period_pos_sales, period_adjustments
                FROM inv
                WHERE true %s
                ORDER BY %s, product_id ASC
                LIMIT ? OFFSET ?
                """.formatted(outerFilter, orderClause),
                new org.springframework.jdbc.core.DataClassRowMapper<>(InventoryStockRow.class),
                pageArgs.toArray());

        return new InventoryReport(w.fromDate(), w.toDate(), ReportQuerySupport.CLUB_ZONE_ID,
                summary, new CoreQueries.Page<>(rows, page, size, total));
    }

    public CoreQueries.Page<InventoryMovementRow> inventoryMovements(int page, int size, String sort,
            LocalDate fromDate, LocalDate toDate, UUID productId, String operation, String q) {
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 30);
        if (operation != null && !operation.isBlank()
                && !Set.of("RECEIPT", "ADJUSTMENT", "POS_SALE").contains(operation.strip().toUpperCase(Locale.ROOT))) {
            throw new BusinessException("Invalid inventory operation filter");
        }
        var args = new ArrayList<Object>();
        args.add(w.fromTs());
        args.add(w.toTs());
        String from = """
                FROM inventory_transactions it
                JOIN products p ON p.id = it.product_id
                LEFT JOIN users u ON u.id = it.actor_id
                WHERE it.created_at >= ? AND it.created_at < ?
                """
                + (productId != null ? addUuidFilter(args, "it.product_id = ?", productId) : "")
                + CoreQueries.filter(args, "it.operation = ?",
                        operation == null || operation.isBlank() ? null : operation.strip().toUpperCase(Locale.ROOT))
                + CoreQueries.filter(args, "strpos(lower(p.code||' '||p.name||' '||it.reason), lower(?)) > 0", q);
        String projection = """
                it.id, it.product_id, p.code AS product_code, p.name AS product_name,
                it.operation, it.quantity_delta, it.before_stock, it.after_stock,
                it.reason, it.actor_id, u.full_name AS actor_name, it.created_at
                """;
        return queries.page(InventoryMovementRow.class, projection, from, args, page, size, sort,
                Map.of("createdAt", "it.created_at", "quantityDelta", "it.quantity_delta", "productCode", "p.code"),
                "it.id");
    }

    public ResponseEntity<byte[]> exportInventoryCsv(LocalDate fromDate, LocalDate toDate,
            String category, String q, String stockStatus, Integer lowStockThreshold) {
        InventoryReport report = inventoryReportPage(0, ReportQuerySupport.MAX_EXPORT_ROWS + 1, "productName,asc",
                fromDate, toDate, category, q, stockStatus, lowStockThreshold);
        if (report.items().totalElements() > ReportQuerySupport.MAX_EXPORT_ROWS) {
            throw new BusinessException("Inventory export exceeds row limit");
        }
        List<List<Object>> rows = report.items().items().stream().map(i -> List.<Object>of(
                i.productCode(),
                i.productName(),
                i.categoryName(),
                i.trackInventory() ? "YES" : "NO",
                i.currentStock() == null ? "N/A" : i.currentStock(),
                i.stockStatus(),
                i.periodReceived(),
                i.periodPosSales(),
                i.periodAdjustments())).toList();

        List<String> headers = List.of(
                "Product Code", "Product Name", "Category", "Track Inventory",
                "Current Stock", "Stock Status", "Period Received", "Period POS Sales", "Period Adjustments Net");
        return CsvExporter.csvResponse(String.format("inventory-report_%s_%s.csv", report.fromDate(), report.toDate()), headers, rows);
    }

    private static ProductSalesRow mapProductRow(java.sql.ResultSet rs, long totalNet) throws java.sql.SQLException {
        long netRev = rs.getLong("net_revenue");
        return new ProductSalesRow(
                rs.getInt("rank"),
                rs.getObject("product_id", UUID.class),
                rs.getString("product_code"),
                rs.getString("product_name"),
                rs.getString("category_code"),
                rs.getString("category_name"),
                rs.getLong("order_count"),
                rs.getLong("quantity_sold"),
                rs.getLong("gross_sales"),
                rs.getLong("discount_allocated"),
                netRev,
                ReportQuerySupport.sharePercent(netRev, totalNet));
    }

    private static String addUuidFilter(List<Object> args, String clause, UUID id) {
        args.add(id);
        return " AND " + clause;
    }

    private static String validateStockStatus(String status) {
        if (status == null || status.isBlank()) return null;
        String upper = status.strip().toUpperCase(Locale.ROOT);
        if (!Set.of("OUT_OF_STOCK", "LOW_STOCK", "IN_STOCK", "UNTRACKED").contains(upper)) {
            throw new BusinessException("Invalid stockStatus; allowed: OUT_OF_STOCK, LOW_STOCK, IN_STOCK, UNTRACKED");
        }
        return upper;
    }

    private static String resolveProductSort(String sort) {
        Map<String, String> allowed = Map.of(
                "netRevenue", "gp.net_revenue",
                "quantitySold", "gp.quantity_sold",
                "grossSales", "gp.gross_sales",
                "productName", "gp.product_name",
                "productCode", "gp.product_code");
        String[] parts = sort.split(",", -1);
        String col = allowed.get(parts[0]);
        if (col == null || parts.length > 2 || (parts.length == 2 && !Set.of("asc", "desc").contains(parts[1]))) {
            throw new BusinessException("Invalid product report sort");
        }
        String dir = parts.length == 2 ? parts[1] : "desc";
        return col + " " + dir;
    }

    private static String resolveInventorySort(String sort) {
        Map<String, String> allowed = Map.of(
                "productName", "product_name",
                "productCode", "product_code",
                "currentStock", "current_stock",
                "periodPosSales", "period_pos_sales");
        String[] parts = sort.split(",", -1);
        String col = allowed.get(parts[0]);
        if (col == null || parts.length > 2 || (parts.length == 2 && !Set.of("asc", "desc").contains(parts[1]))) {
            throw new BusinessException("Invalid inventory report sort");
        }
        String dir = parts.length == 2 ? parts[1] : "asc";
        return col + " " + dir + ("current_stock".equals(col) ? " NULLS LAST" : "");
    }
}
