package com.example.game108.service;

import com.example.game108.auth.User;
import com.example.game108.websocket.SessionManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.mockito.Mockito;

/** Testlar uchun GameService (bazasiz, vaqt qo'lda) */
final class TestServices {

    private TestServices() {}

    static GameService gameService(ManualScheduler scheduler) {
        return new GameService(new SessionManager(new ObjectMapper()), scheduler,
                Mockito.mock(ResultRepository.class), 0, 0, 0);
    }

    static User user(long id, String name) {
        return new User(id, null, null, name, null, true);
    }
}
