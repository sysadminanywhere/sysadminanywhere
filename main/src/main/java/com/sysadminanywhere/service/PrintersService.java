package com.sysadminanywhere.service;

import com.sysadminanywhere.common.PageResponse;

import com.sysadminanywhere.client.directory.PrintersServiceClient;
import com.sysadminanywhere.common.directory.dto.EntryDto;
import com.sysadminanywhere.common.directory.dto.BulkDeleteDto;
import com.sysadminanywhere.common.directory.dto.BulkOperationResult;
import com.sysadminanywhere.common.directory.dto.PrinterMetadata;
import com.sysadminanywhere.common.directory.model.PrinterEntry;
import lombok.SneakyThrows;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class PrintersService {

    private final LdapService ldapService;
    private final PrintersServiceClient printersServiceClient;

    public PrintersService(LdapService ldapService, PrintersServiceClient printersServiceClient) {
        this.ldapService = ldapService;
        this.printersServiceClient = printersServiceClient;
    }

    @SneakyThrows
    public Page<PrinterEntry> getAll(Pageable pageable, String filters, String... attributes) {
        try {
            return getAllOrThrow(pageable, filters, attributes);
        } catch (RuntimeException exception) {
            return new PageImpl<>(new ArrayList<>(), pageable, 0);
        }
    }

    public Page<PrinterEntry> getAllOrThrow(Pageable pageable, String filters, String... attributes) {
        PageResponse<PrinterEntry> response = printersServiceClient.getAll(
                pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort().toString(),
                filters, attributes);
        return new PageImpl<>(response.content(), PageRequest.of(response.page(), response.size()),
                response.totalElements());
    }

    @SneakyThrows
    public List<PrinterEntry> getAll(String filters, String... attributes) {
        try {
            return getAllOrThrow(filters, attributes);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    public List<PrinterEntry> getAllOrThrow(String filters, String... attributes) {
        return printersServiceClient.getList(filters, attributes);
    }

    public List<PrinterEntry> getAll() {
        List<EntryDto> list = ldapService.searchWithAttributes("(objectClass=printQueue)",
                "cn");

        List<PrinterEntry> items = new ArrayList<>();

        if(list != null) {
            for (EntryDto entryDto : list) {
                PrinterEntry item = new PrinterEntry();
                item.setCn(entryDto.getAttributes().get("cn").toString());
                items.add(item);
            }
        }

        return items;
    }

    public PrinterEntry getByCN(String cn) {
        return printersServiceClient.getByCN(cn);
    }

    public void updateMetadata(String distinguishedName, PrinterMetadata metadata) {
        printersServiceClient.updateMetadata(distinguishedName, metadata);
    }

    @SneakyThrows
    public void delete(String distinguishedName) {
        printersServiceClient.delete(distinguishedName);
    }

    public BulkOperationResult bulkDelete(List<PrinterEntry> printers) {
        List<String> distinguishedNames = printers.stream()
                .map(PrinterEntry::getDistinguishedName)
                .filter(name -> name != null && !name.isBlank())
                .toList();
        return printersServiceClient.bulkDelete(new BulkDeleteDto(distinguishedNames));
    }

    public BulkOperationResult bulkDeleteDistinguishedNames(List<String> distinguishedNames) {
        return printersServiceClient.bulkDelete(new BulkDeleteDto(distinguishedNames));
    }

    public String getDefaultContainer() {
        return ldapService.getUsersContainer();
    }

    public LdapService getLdapService() {
        return ldapService;
    }

}
