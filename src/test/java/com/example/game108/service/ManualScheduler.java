package com.example.game108.service;

import java.util.ArrayList;
import java.util.List;

/** Testda vaqtni qo'lda boshqarish: vazifalar navbatga yig'iladi, runPending() bilan bajariladi. */
class ManualScheduler implements GameScheduler {

    final List<Runnable> pending = new ArrayList<>();

    @Override
    public void schedule(Runnable task, long delayMs) { pending.add(task); }

    /** Hozir navbatda turgan vazifalarni bajaradi (ular qo'shgan yangilari keyingi chaqiruvga qoladi) */
    int runPending() {
        List<Runnable> now = new ArrayList<>(pending);
        pending.clear();
        now.forEach(Runnable::run);
        return now.size();
    }
}
