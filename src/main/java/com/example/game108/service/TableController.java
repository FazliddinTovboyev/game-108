package com.example.game108.service;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Ochiq stollar ro'yxati (lobbi ekrani har necha soniyada so'raydi) */
@RestController
@RequiredArgsConstructor
public class TableController {

    private final GameService games;

    @GetMapping("/api/tables")
    public List<Map<String, Object>> tables(@RequestParam(required = false) Integer players,
                                            @RequestParam(required = false) String speed) {
        return games.listTables(players, speed);
    }
}
