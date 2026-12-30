package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.common.directory.dto.FreeIpaPasswordPolicyDto;
import com.vaadin.flow.component.html.Span;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FreeIpaPasswordPoliciesDialogTest {
    @Test
    void kerberosWritePreservesReadErrorsAndDoesNotReloadPasswordPolicies() {
        var client = mock(LdapCatalogClient.class);
        when(client.passwordPolicies()).thenReturn(new FreeIpaPasswordPolicyDto.Listing(List.of(), false));
        var dialog = new FreeIpaPasswordPoliciesDialog(client, key -> key);
        var status = new Span();
        dialog.updateKerberos(status, () -> {
            throw HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden", HttpHeaders.EMPTY, null, null);
        }, () -> fail("A refused change must not reload the editor"));
        assertEquals("freeipa.write_denied", status.getText());

        dialog.updateKerberos(status, () -> {}, () -> status.setText("freeipa.policy_read_denied"));
        assertEquals("freeipa.policy_read_denied", status.getText());
        dialog.updateKerberos(status, () -> {}, () -> {});
        assertEquals("freeipa.write_done", status.getText());
        verify(client, times(1)).passwordPolicies();
    }
}
