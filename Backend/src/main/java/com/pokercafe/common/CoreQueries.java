package com.pokercafe.common;

import java.util.*;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Component;

@Component
public class CoreQueries {
    public record Page<T>(List<T> items,int page,int size,long totalElements) {}
    private final JdbcTemplate db;
    public CoreQueries(JdbcTemplate db) { this.db=db; }

    public <T> T one(Class<T> type,String sql,Object... args) {
        return db.query(sql,new DataClassRowMapper<>(type),args).stream().findFirst()
                .orElseThrow(()->new ResourceNotFoundException("Resource not found"));
    }
    public <T> Page<T> page(Class<T> type,String projection,String from,List<Object> args,
            int page,int size,String sort,Map<String,String> allowed,String tie) {
        if(page<0 || size<1 || size>100) throw new BusinessException("Invalid page or size");
        String[] parts=sort.split(",",-1);
        String column=allowed.get(parts[0]);
        if(column==null || parts.length>2 || (parts.length==2 && !Set.of("asc","desc").contains(parts[1])))
            throw new BusinessException("Invalid sort");
        String direction=parts.length==2 ? parts[1] : "asc";
        long total=db.queryForObject("SELECT count(*) "+from,Long.class,args.toArray());
        var values=new ArrayList<>(args);
        values.add(size); values.add((long)page*size);
        var rows=db.query("SELECT "+projection+" "+from+" ORDER BY "+column+" "+direction+", "+tie+
                " LIMIT ? OFFSET ?",new DataClassRowMapper<>(type),values.toArray());
        return new Page<>(rows,page,size,total);
    }
    public boolean exists(String sql,Object... args) {
        return Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS("+sql+")",Boolean.class,args));
    }
    public static UUID actor() {
        return UUID.fromString(org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName());
    }
    public static String filter(List<Object> args,String condition,Object value) {
        if(value==null) return "";
        if(value instanceof String s && s.isBlank()) return "";
        args.add(value instanceof String s ? s.strip() : value);
        return " AND "+condition;
    }
}
