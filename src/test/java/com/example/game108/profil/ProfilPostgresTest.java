package com.example.game108.profil;

import com.example.game108.auth.AuthService;
import com.example.game108.postgres.PostgresBaza;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Serverdagi baza — PostgreSQL. ProfilTest'ning barcha sinovlari (statistika, yutuqlar, sovg'a, reyting,
 * do'stlar, bezaklar) shu yerda haqiqiy PostgreSQL'da qayta o'tkaziladi; Flyway migratsiyalari ham.
 */
class ProfilPostgresTest extends ProfilTest {

    @DynamicPropertySource
    static void baza(DynamicPropertyRegistry r) { PostgresBaza.ulash(r); }

    @Autowired JdbcTemplate jdbc;
    @Autowired AuthService auth;

    @Test
    void haqiqiy_postgresql_va_migratsiyalar() {
        String v = jdbc.queryForObject("SELECT version()", String.class);
        assertTrue(v.startsWith("PostgreSQL"), v);
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success", Integer.class);
        assertTrue(n >= 3, "migratsiyalar: " + n);
    }

    @Test
    void mehmon_kirishi_va_sessiya() {
        var login = auth.loginGuest("Pg mehmon");
        assertTrue(auth.findByToken(login.token()).isPresent());
        auth.logout(login.token());
        assertTrue(auth.findByToken(login.token()).isEmpty());
        auth.cleanupSessions();
    }
}
