package com.paylink.shared.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class RootController {
    @GetMapping("/api/info")
    public Map<String, String> info() {
        return Map.of(
                "application", "PayLink",
                "status", "running",
                "message", "PayLink digital wallet and bill-payment platform is ready"
        );
    }
}
