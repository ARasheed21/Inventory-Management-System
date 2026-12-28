package com.example.inventory.web;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin")
public class AdminInventoryController {

    @GetMapping("/inventory")
    @ApiResponse(responseCode = "200", description = "The caller is an admin",
            content = @Content(mediaType = MediaType.TEXT_PLAIN_VALUE, schema = @Schema(type = "string")))
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<String> inventory() {
        return ResponseEntity.ok("Inventory administration access granted");
    }
}
