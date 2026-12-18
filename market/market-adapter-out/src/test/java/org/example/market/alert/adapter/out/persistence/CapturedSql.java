package org.example.market.alert.adapter.out.persistence;

import org.hibernate.resource.jdbc.spi.StatementInspector;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** 테스트에서 Hibernate 가 실행한 SQL 을 모은다({@code hibernate.session_factory.statement_inspector}). */
public class CapturedSql implements StatementInspector {

    private static final List<String> STATEMENTS = new CopyOnWriteArrayList<>();

    @Override
    public String inspect(String sql) {
        STATEMENTS.add(sql.toLowerCase());
        return sql;
    }

    public static void clear() {
        STATEMENTS.clear();
    }

    public static List<String> selects() {
        return STATEMENTS.stream().filter(sql -> sql.startsWith("select")).toList();
    }
}
