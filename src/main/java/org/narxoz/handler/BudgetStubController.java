package org.narxoz.handler;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stand-in for the external budget service on the public demo server, where no real one exists.
 * Off unless app.budget-stub.enabled=true. The server then calls itself (APP_DOWNSTREAM_BASEURL=http://localhost:PORT)
 * through the normal RestClient, so approve still runs the real required call before the status change.
 * It answers 200 with no body and stores nothing.
 */
@RestController
@RequestMapping
@Hidden
@ConditionalOnProperty(name = "app.budget-stub.enabled", havingValue = "true")
public class BudgetStubController {
    @PostMapping("/budget/reservations")
    ResponseEntity<Void> reserve() {
        return ResponseEntity.ok().build();
    }
}
