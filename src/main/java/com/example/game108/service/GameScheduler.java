package com.example.game108.service;

/** Kechiktirilgan vazifalar (navbat taymeri, bot yurishi). Testda qo'lda boshqariladi. */
public interface GameScheduler {
    void schedule(Runnable task, long delayMs);
}
