package com.example.game108.service;

import com.example.game108.model.GameState;

/** O'yin tugaganda chaqiriladi (masalan, Telegram'ga natija yuborish). Tez qaytishi kerak. */
public interface GameEndListener {
    void gameEnded(GameState state);
}
