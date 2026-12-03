package com.example.game108;

import com.example.game108.auth.AuthService;
import com.example.game108.auth.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class Game108ApplicationTests {

    @Autowired AuthService auth;

    @Test
    void contextLoads() {
    }

    @Test
    void mehmon_kirishi_va_sessiya() {
        AuthService.Login l = auth.loginGuest("  Mehmon Ali ");
        assertEquals("Mehmon Ali", l.user().displayName());
        assertTrue(l.user().guest());

        User u = auth.findByToken(l.token()).orElseThrow();
        assertEquals(l.user().id(), u.id());

        auth.logout(l.token());
        assertTrue(auth.findByToken(l.token()).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> auth.loginGuest("x"));
    }
}
