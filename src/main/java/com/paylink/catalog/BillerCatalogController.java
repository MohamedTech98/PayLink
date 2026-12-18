package com.paylink.catalog;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Public catalog discovery endpoints; admin mutations remain behind the shared role guard. */
@RestController
@RequestMapping("/api/catalog/billers")
public class BillerCatalogController {
    private final BillerCatalogService catalog;

    public BillerCatalogController(final BillerCatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    public List<BillerDefinition> listActiveBillers() {
        return catalog.listActiveBillers();
    }

    @GetMapping("/{billerCode}/services")
    public List<BillerServiceDefinition> listActiveServices(@PathVariable final String billerCode) {
        try {
            return catalog.listActiveServices(billerCode);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Biller is unknown or disabled: " + billerCode, exception);
        }
    }
}
