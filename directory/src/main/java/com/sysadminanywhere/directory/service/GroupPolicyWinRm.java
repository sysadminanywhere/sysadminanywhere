package com.sysadminanywhere.directory.service;

import io.cloudsoft.winrm4j.client.PayloadEncryptionMode;
import io.cloudsoft.winrm4j.client.WinRmClientContext;
import io.cloudsoft.winrm4j.winrm.WinRmTool;
import lombok.extern.slf4j.Slf4j;
import org.apache.http.client.config.AuthSchemes;

@Slf4j
final class GroupPolicyWinRm {
    private GroupPolicyWinRm() {
    }

    static String execute(String computer, String username, String password, String script) {
        if (password == null) return "";
        try {
            WinRmClientContext context = WinRmClientContext.newInstance();
            try {
                var tool = WinRmTool.Builder.builder(computer, username, password)
                        .useHttps(true)
                        .authenticationScheme(AuthSchemes.NTLM)
                        .payloadEncryptionMode(PayloadEncryptionMode.OFF)
                        .context(context)
                        .build();
                tool.setConnectionTimeout(5_000L);
                tool.setOperationTimeout(10_000L);
                tool.setReceiveTimeout(15_000L);
                tool.setRetriesForConnectionFailures(0);
                tool.neverRetryReceiveAfterOperationTimeout();
                var response = tool.executePs(script);
                return response.getStatusCode() == 0 ? response.getStdOut().strip() : "";
            } finally {
                context.shutdown();
            }
        } catch (RuntimeException exception) {
            log.debug("Group Policy WinRM query failed for {}", computer, exception);
            return "";
        }
    }
}
