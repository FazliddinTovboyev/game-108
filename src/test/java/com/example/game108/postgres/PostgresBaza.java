package com.example.game108.postgres;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.springframework.test.context.DynamicPropertyRegistry;

/** Test uchun haqiqiy PostgreSQL (prod'dagi bilan bir xil dialekt) — bir marta ishga tushadi, JVM tugaganda to'xtaydi */
public final class PostgresBaza {

    private static EmbeddedPostgres pg;

    private PostgresBaza() {}

    public static synchronized void ulash(DynamicPropertyRegistry r) {
        try {
            if (pg == null) {
                pg = EmbeddedPostgres.builder().start();
                Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                    try { pg.close(); } catch (Exception ignored) {}
                }));
            }
        } catch (Exception e) {
            throw new IllegalStateException("Embedded PostgreSQL ishga tushmadi", e);
        }
        r.add("spring.datasource.url", () -> pg.getJdbcUrl("postgres", "postgres"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "");
    }
}
