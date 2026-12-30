package com.sysadminanywhere.directory.controller;

import com.sysadminanywhere.common.PageResponse;
import com.sysadminanywhere.common.directory.model.PrinterEntry;
import com.sysadminanywhere.common.directory.dto.BulkDeleteDto;
import com.sysadminanywhere.common.directory.dto.BulkOperationResult;
import com.sysadminanywhere.common.directory.dto.PrinterMetadata;
import com.sysadminanywhere.directory.service.PrintersService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/printers")
@RequiredArgsConstructor
public class PrintersController {

    private final PrintersService printersService;

    /**
     * Получение всех принтеров с постраничным выводом и фильтрацией
     */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<PageResponse<PrinterEntry>> getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "") String sort,
            @RequestParam String filters,
            @RequestParam String[] attributes) {

        try {
            Pageable pageable = Pageable.ofSize(size).withPage(page);
            Page<PrinterEntry> result = printersService.getAll(pageable, filters, attributes);
            log.info("Retrieved printers with filters");

            PageResponse<PrinterEntry> response = new PageResponse<>(
                    result.getContent(),
                    result.getNumber(),
                    result.getSize(),
                    result.getTotalElements(),
                    result.getTotalPages()
            );
            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            log.warn("Invalid LDAP filter: {}", e.getMessage());
            return ResponseEntity.badRequest().build();

        } catch (Exception e) {
            log.error("Error retrieving printers", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Получение списка принтеров без постраничного вывода
     */
    @GetMapping("/list")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<List<PrinterEntry>> getList(
            @RequestParam String filters,
            @RequestParam String[] attributes) {

        try {
            List<PrinterEntry> result = printersService.getAll(filters, attributes);
            log.info("Retrieved printers list with filters");

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException e) {
            log.warn("Invalid LDAP filter: {}", e.getMessage());
            return ResponseEntity.badRequest().build();

        } catch (Exception e) {
            log.error("Error retrieving printers list", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Получение принтера по CN (Common Name)
     */
    @GetMapping("/{cn}")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<PrinterEntry> getByCN(@PathVariable String cn) {
        try {
            if (cn == null || cn.isBlank()) {
                log.warn("Invalid CN provided");
                return ResponseEntity.badRequest().build();
            }

            PrinterEntry result = printersService.getByCN(cn);
            log.info("Retrieved printer by CN: {}", cn);

            return ResponseEntity.ok(result);

        } catch (Exception e) {
            log.error("Error retrieving printer by CN: {}", cn, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @PostMapping("/metadata")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> updateMetadata(@RequestParam @NotBlank String distinguishedName,
                                               @Valid @RequestBody PrinterMetadata metadata) throws LdapException {
        printersService.updateMetadata(distinguishedName, metadata);
        return ResponseEntity.noContent().build();
    }

    /**
     * Удаление принтера
     */
    @DeleteMapping
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<?> delete(
            @RequestParam @NotBlank(message = "DistinguishedName cannot be empty") String distinguishedName) {

        try {
            printersService.delete(distinguishedName);
            log.info("Printer deleted: {}", distinguishedName);

            return ResponseEntity.noContent().build();

        } catch (Exception e) {
            log.error("Error deleting printer: {}", distinguishedName, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Failed to delete printer"));
        }
    }

    @PostMapping("/bulk/delete")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<BulkOperationResult> bulkDelete(@RequestBody BulkDeleteDto request) {
        if (request == null || request.getDistinguishedNames() == null || request.getDistinguishedNames().isEmpty()) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(printersService.bulkDelete(request.getDistinguishedNames()));
    }

}
