package com.pokercafe;

import com.pokercafe.common.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CoreQueriesTest {
    @Test void rejectsInvalidPagingAndSortBeforeQueryingDatabase() {
        var db=mock(JdbcTemplate.class);
        var queries=new CoreQueries(db);
        var columns=Map.of("name","name");
        for (String sort:List.of("unknown","name,reverse","name,asc,extra",""))
            assertThrows(BusinessException.class,()->queries.page(String.class,"name","FROM products",List.of(),0,20,sort,columns,"id"));
        for (int size:List.of(0,101))
            assertThrows(BusinessException.class,()->queries.page(String.class,"name","FROM products",List.of(),0,size,"name",columns,"id"));
        assertThrows(BusinessException.class,()->queries.page(String.class,"name","FROM products",List.of(),-1,20,"name",columns,"id"));
        verifyNoInteractions(db);
    }

    @Test void filterSkipsBlankStringsAndTrimsSearchTerms() {
        var args=new ArrayList<Object>();
        assertEquals("",CoreQueries.filter(args,"name=?",null));
        assertEquals("",CoreQueries.filter(args,"name=?","   "));
        assertEquals(" AND name=?",CoreQueries.filter(args,"name=?","  Tea  "));
        assertEquals(" AND active=?",CoreQueries.filter(args,"active=?",true));
        assertEquals(List.of("Tea",true),args);
    }

    @Test void pageBuildsAllowlistedOrderAndPagination() {
        var db=mock(JdbcTemplate.class);
        when(db.queryForObject(eq("SELECT count(*) FROM products"),eq(Long.class),any(Object[].class))).thenReturn(5L);
        when(db.query(contains("ORDER BY price desc, id LIMIT ? OFFSET ?"),org.mockito.ArgumentMatchers.<RowMapper<String>>any(),any(Object[].class)))
                .thenReturn(List.of("ItemA"));
        var page=new CoreQueries(db).page(String.class,"name","FROM products",List.of(),1,2,"price,desc",Map.of("price","price"),"id");
        assertEquals(List.of("ItemA"),page.items());
        assertEquals(1,page.page());
        assertEquals(2,page.size());
        assertEquals(5L,page.totalElements());
    }
}
