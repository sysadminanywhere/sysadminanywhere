package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.Applicability;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.PolicySource;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.Row;

final class GroupPolicyLocalRsop {
    private static final String POLICY_SCRIPT = """
            $ErrorActionPreference = 'Stop'
            function Read-LocalPolicy($scope, $account) {
                $file = Join-Path ([IO.Path]::GetTempPath()) ('saa-rsop-' + [guid]::NewGuid().ToString('N') + '.xml')
                try {
                    $gpArgs = @('/scope', $scope, '/x', $file, '/f')
                    if ($account) { $gpArgs += @('/user', $account) }
                    & "$env:SystemRoot\\System32\\gpresult.exe" @gpArgs 2>$null | Out-Null
                    if ($LASTEXITCODE -ne 0) { return 'UNDETERMINED||' }
                    [xml]$result = Get-Content -LiteralPath $file -Raw
                    $node = if ($scope -eq 'computer') { 'ComputerResults' } else { 'UserResults' }
                    $scopeResult = $result.SelectSingleNode("/*[local-name()='Rsop']/*[local-name()='$node']")
                    if ($null -eq $scopeResult -or
                            ($account -and $scopeResult.SelectSingleNode("*[local-name()='Name']").InnerText -ine $account)) {
                        return 'UNDETERMINED||'
                    }
                    $local = $scopeResult.SelectSingleNode("*[local-name()='GPO'][*[local-name()='Path']/*[local-name()='Identifier']='LocalGPO']")
                    if ($null -eq $local) { return 'DOES_NOT_APPLY||' }
                    $orders = $local.SelectNodes("*[local-name()='Link']/*[local-name()='AppliedOrder']")
                    $enabled = $local.SelectSingleNode("*[local-name()='Enabled']").InnerText
                    $version = $local.SelectSingleNode("*[local-name()='VersionSysvol']").InnerText
                    $status = 'UNDETERMINED'
                    if ($orders.Count -gt 0) {
                        $applied = $orders | Where-Object { [uint32]$_.InnerText -gt 0 }
                        $status = if ($applied) { 'APPLIES' } else { 'DOES_NOT_APPLY' }
                    } elseif ($enabled -eq 'false' -or
                              $local.SelectSingleNode("*[local-name()='IsValid']").InnerText -eq 'false' -or
                              $local.SelectSingleNode("*[local-name()='FilterAllowed']").InnerText -eq 'false' -or
                              $local.SelectSingleNode("*[local-name()='AccessDenied']").InnerText -eq 'true') {
                        $status = 'DOES_NOT_APPLY'
                    }
                    "$status|$enabled|$version"
                } catch {
                    'UNDETERMINED||'
                } finally {
                    if (Test-Path -LiteralPath $file) { Remove-Item -LiteralPath $file -Force -ErrorAction SilentlyContinue }
                }
            }

            'computer|' + (Read-LocalPolicy 'computer')
            $sid = '%s'
            if ($sid) {
                try {
                    $identity = [Security.Principal.SecurityIdentifier]::new($sid)
                    $account = $identity.Translate([Security.Principal.NTAccount]).Value
                    'user|' + (Read-LocalPolicy 'user' $account)
                } catch { 'user|UNDETERMINED||' }
            }
            """;

    private record Section(Applicability applicability, Boolean enabled, Integer version) {
        private static final Section UNKNOWN = new Section(Applicability.UNDETERMINED, null, null);
    }

    private GroupPolicyLocalRsop() {
    }

    static Row read(String computer, String username, String password, boolean userSelected, String userSid) {
        String sid = userSelected && userSid != null && userSid.matches("S-1-[0-9]+(?:-[0-9]+){1,15}")
                ? userSid : "";
        return localPolicy(GroupPolicyWinRm.execute(computer, username, password, POLICY_SCRIPT.formatted(sid)), userSelected);
    }

    static Row localPolicy(String response, boolean userSelected) {
        Section computer = Section.UNKNOWN;
        Section user = Section.UNKNOWN;
        for (String line : response.lines().toList()) {
            var fields = line.split("\\|", -1);
            if (fields.length != 4) continue;
            if ("computer".equals(fields[0])) computer = readSection(fields);
            if ("user".equals(fields[0])) user = readSection(fields);
        }
        return new Row(null, null, userSelected ? user.enabled() : null, computer.enabled(),
                userSelected ? user.version() : null, computer.version(), null, null,
                null, userSelected ? user.applicability() : null, null, computer.applicability(), PolicySource.LOCAL);
    }

    private static Section readSection(String[] fields) {
        var applicability = switch (fields[1]) {
            case "APPLIES" -> Applicability.APPLIES;
            case "DOES_NOT_APPLY" -> Applicability.DOES_NOT_APPLY;
            default -> Applicability.UNDETERMINED;
        };
        Boolean enabled = switch (fields[2]) {
            case "true" -> true;
            case "false" -> false;
            default -> null;
        };
        Integer version = null;
        if (fields[3].matches("[0-9]{1,5}")) {
            int parsed = Integer.parseInt(fields[3]);
            if (parsed <= 0xffff) version = parsed;
        }
        return new Section(applicability, enabled, version);
    }
}
