package com.example.game108.service;

import com.example.game108.model.GameState;
import com.example.game108.model.Player;

/** O'yin tugaganda chaqiriladi (masalan, Telegram'ga natija yuborish). Tez qaytishi kerak. */
public interface GameEndListener {
    void gameEnded(GameState state);

    /**
     * O'yinchi o'yinni tashlab ketdi (3 marta yurmay chiqarildi). Reyting uchun:
     * u mag'lub sanalib, elosi stolda qolgan odam o'yinchilarga o'tadi.
     * {@code kicked} allaqachon {@code state} dan olib tashlangan bo'ladi.
     */
    default void playerAbandoned(GameState state, Player kicked) {}
}
