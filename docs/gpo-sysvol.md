# Active Directory group policy setup

1. Connect the Directory service to the domain controller by DNS name over LDAPS with certificate verification enabled.
2. Sign in with an AD account authorized to manage the target objects and open **Group policies**.

Listing policies, managing links and inheritance, renaming policies, and changing section flags use the existing LDAPS connection.

## Optional SYSVOL version check

Directory can compare the AD `versionNumber` with the `Version` in the matching GPO template's `GPT.INI`. Mount the `Policies` directory from the AD domain's SYSVOL share into the Directory container and set `DIRECTORY_GPO_SYSVOL_POLICIES_PATH` to its path inside the container. Use the same domain controller for LDAP and SYSVOL to avoid comparing replicas at different stages of replication.

Grant the mount identity read access to the relevant policy folders. Prefer a read-only mount and keep the mount credentials in the host or cluster secret store. Directory reads `GPT.INI` and the computer security template `Machine/Microsoft/Windows NT/SecEdit/GptTmpl.inf` for a policy that the operator can read through LDAP.

For Docker Compose, mount SYSVOL on the Docker host and supply an override alongside the normal Compose file.

```yaml
services:
  directory:
    environment:
      DIRECTORY_GPO_SYSVOL_POLICIES_PATH: /mnt/sysvol-policies
    volumes:
      - /srv/sysvol/example.com/Policies:/mnt/sysvol-policies:ro
```

For Kubernetes, use the cluster's SMB storage integration and mount the domain's `Policies` directory through a read-only volume in the Directory pod. Set the same environment variable to the container mount path. Both deployments use the existing Linux image.

In the AD Group Policies screen, select a policy and use **Check SYSVOL**. The result distinguishes an unconfigured mount, missing template, unreadable or invalid data, matching versions, and a mismatch.

The same dialog shows supported values configured in the selected GPO. It reads numeric password and lockout settings, Kerberos settings, and legacy event audit settings. These are stored template values. Effective settings depend on policy applicability and precedence. [Microsoft security template syntax](https://learn.microsoft.com/en-us/openspecs/windows_protocols/ms-gpsb/fa15485d-ae9f-456e-a08f-81f2e5725a7e)

## Windows Server 2022 and Active Directory setup

SysadminAnywhere uses LDAP for listing GPOs and changing their names, section flags, direct links, and inheritance settings. The SYSVOL check reads `GPT.INI` through a read-only mount. These features require neither a Windows worker nor a WinRM session during normal operation.

### LDAPS and trust

1. Use the controller's DNS name and verify that it resolves from the Directory container. On this test installation, the controller is `WIN-4VEK5HJAPSG.example.com` at `192.168.245.129`. Configure DNS for the container or add a lab-only hostname mapping. Use the same controller for LDAPS and SYSVOL.
2. On the controller, verify that the certificate has Server Authentication EKU, contains the controller FQDN and has an associated private key. Use the existing AD CS certificate if it meets these requirements. Export the public CA certificate on the CA server with the following commands. For a CA hierarchy, obtain the approving root and any intermediate CA certificates from the CA administrator.

   ```powershell
   certutil.exe "-ca.cert" "$env:TEMP\sysadminanywhere-ad-ca.cer"
   Get-FileHash "$env:TEMP\sysadminanywhere-ad-ca.cer" -Algorithm SHA256
   ```

3. Transfer the public certificate through a trusted channel and compare its SHA-256 hash with the value reported on the CA server. Import the verified CA certificate into a dedicated Directory JVM truststore. Store it outside Git and mount it read-only. Test the LDAPS connection by FQDN with certificate and hostname verification before signing in.

   ```text
   DIRECTORY_PROVIDER=AD
   LDAP_SERVER=WIN-4VEK5HJAPSG.example.com
   LDAP_PORT=636
   LDAP_USE_SSL=true
   LDAP_VERIFY_CERTIFICATE=true
   LDAP_ADMIN_GROUP_DNS=CN=SysadminAnywhere-GPO-Operators,OU=GPO-Lab,DC=example,DC=com
   JAVA_TOOL_OPTIONS=-Djavax.net.ssl.trustStore=/certs/ad-truststore.p12
   ```

   Set `DIRECTORY_PROVIDER=AD` on Main as well. If the JVM truststore is password-protected, supply the matching JVM truststore password from deployment secrets. If Directory connects to other HTTPS services, include the required trusted CAs for those services too.

### Delegation and SYSVOL

- Create or reuse an empty test OU and a test GPO. Use a dedicated domain group for test operators, and use that group's DN in `LDAP_ADMIN_GROUP_DNS`. Within SysadminAnywhere this is the AD administrator role, so give membership only to operators who should see administration screens. AD ACLs determine which directory objects these accounts may actually change. Operators sign out and back in after changes to group membership.
- On the test OU itself, open **Active Directory Users and Computers → View → Advanced Features → OU Properties → Security → Advanced**. Add the operator group and grant **Write gPLink** for link changes and **Write gPOptions** for inheritance changes. Scope the ACE to **This object only**. Delegating at a domain or site expands the affected scope and should be a separate decision.
- For the test GPO, grant the operator group read access and delegate **Write displayName** and **Write flags** on its AD Group Policy Container if the operator needs to rename it or change its section status. The container DN is `CN={GPO-GUID},CN=Policies,CN=System,DC=example,DC=com`. Review the GPO's permissions in GPMC and change only these two property permissions on the test GPO object. Keep the existing default-policy permissions.
- Use a domain identity with read access to the relevant files in `\\WIN-4VEK5HJAPSG.example.com\SYSVOL\example.com\Policies` for the SMB mount. Confirm that it can read `GPT.INI` and that the mount is read-only. Use SMB 3 and encryption when supported by the client and server. Provide the mount credentials through the Docker host's or Kubernetes cluster's secret mechanism.
- Restrict network reachability of TCP 636 and 445 to the Directory and SMB-mount clients on the lab network as appropriate. For normal app operation, leave existing WinRM, LDAP signing and channel binding settings in place.

### Prepare an empty test OU and an unlinked GPO

Run the following on the **test domain controller** in Windows PowerShell with the Active Directory and Group Policy modules installed. It creates a new OU and an empty unlinked GPO and prints their identifiers. It makes no changes to existing policies or OUs.

```powershell
$ErrorActionPreference = 'Stop'
Import-Module ActiveDirectory
Import-Module GroupPolicy

$domain = Get-ADDomain
if ($domain.DNSRoot -ne 'example.com') { throw 'Unexpected lab domain.' }
$label = 'SysadminAnywhere-GPO-Lab-' + (Get-Date -Format 'yyyyMMdd-HHmmss')
$ou = New-ADOrganizationalUnit -Name $label -Path $domain.DistinguishedName `
    -ProtectedFromAccidentalDeletion $true -PassThru
$policy = New-GPO -Name $label -Domain $domain.DNSRoot -Server $domain.PDCEmulator
$ou | Select-Object DistinguishedName
$policy | Select-Object DisplayName, Id
```

Use these objects for LDAP writes in the application. During the link test, keep the OU empty and leave the GPO settings empty. Remove the test link at the end and restore test values for inheritance and policy section flags.

### Validation on the lab domain

1. From the Directory runtime, verify LDAPS against the installed CA and confirm that the LDAP connection reaches the controller reported by AD RootDSE.
2. Sign in as a delegated operator. Open **Group policies**, select the test GPO and run **Check SYSVOL**. Record both versions and the comparison result.
3. On the empty test OU, add and remove a test link, change its order and state, and toggle block inheritance. Verify that an account without the required AD ACL gets an access-denied result. For section and name changes, verify the exact test GPO through LDAP and GPMC.
4. Restore the initial state of the test OU and GPO and confirm there are no remaining test links.

On the Windows Server 2022 lab, TCP 636 and 445 responded. The host verified the LDAPS certificate chain and controller FQDN using the CA certificate exported from Windows. The separate Docker Directory container uses that CA in its JVM truststore, started in AD mode and denied unauthenticated access to the GPO API. The test UI is bound to `127.0.0.1:18083`; Directory is bound to `127.0.0.1:18082`. The lab uses the existing AD administrator group mapping until a dedicated operator group is delegated. The signed-in browser showed both default GPOs and their LDAP versions, the direct domain link, and both policies in the Domain Controllers OU inheritance view. The SYSVOL check reported an unconfigured mount. Authenticated SYSVOL access and delegated writes are still open.

On 2026-12-04, a domain administrator used the Docker-hosted UI to create a disabled, non-enforced direct link at order 1 from the empty GPO to the matching lab OU, both named SysadminAnywhere-GPO-Lab-20261204-022448. The direct links grid showed the saved link and then reported no direct links after removal. The lab OU and GPO were retained.

The Windows Docker host reached TCP 445 on the lab controller, but its local Windows account could not authenticate to SYSVOL. For a live check, resolve the controller FQDN on the SMB client, then authenticate with a domain identity that can read SYSVOL. For a one-time check from Windows PowerShell, prompt for the password interactively and remove the connection when finished.

```powershell
$share = '\\WIN-4VEK5HJAPSG.example.com\SYSVOL'
$identity = Read-Host 'Domain account (DOMAIN\username or UPN)'
net.exe use $share '*' "/user:$identity" /persistent:no
if ($LASTEXITCODE -ne 0) { throw 'SYSVOL authentication failed' }
try {
    Get-Content -LiteralPath (Join-Path $share 'example.com\Policies\{631322A1-B4E5-4103-A470-0660C2FB730E}\GPT.INI') -ErrorAction Stop
} finally {
    net.exe use $share /delete
}
```

Run this check from a Windows session without an existing connection to that SYSVOL share. It verifies SMB reachability, authentication and file access from Windows. The application check still requires a read-only mount visible to the Docker engine and Directory container.


Microsoft references: [LDAPS certificate setup](https://learn.microsoft.com/en-us/windows-server/identity/ad-ds/configure-ldap-signing-certificates), [Certutil CA export](https://learn.microsoft.com/en-us/windows-server/administration/windows-commands/certutil#-cacert), [Group Policy linking and permissions](https://learn.microsoft.com/en-us/powershell/module/grouppolicy/new-gplink).

On December 12, 2026, a PowerShell check on the lab controller confirmed that SYSVOL and NETLOGON were published. The LDAP and GPT.INI versions matched for Default Domain Policy (3), Default Domain Controllers Policy (4), and the lab GPO (0). The Windows host received SMB access denied. Reading SYSVOL from the Directory container still needs verification.

After adding a DNS rule for the lab domain, Windows DC Locator found the KDC. A JVM probe from the host obtained both a Kerberos TGT and a CIFS service ticket for the domain controller. The Windows runas /netonly session still failed to obtain a ticket, and SMB access from that session remains unverified.

On December 13, 2026, the lab created four temporary GPOs using native Windows tools and verified that each local SYSVOL GPT.INI version matched its AD version. The browser report and CSV matched the applied order in gpresult for the site, domain and domain controllers OU, including an enforced link, a security denial and a WMI non-match. A separate temporary root GPO with link order 1 applied password history 26 over a direct AD value of 25. The policies and their SYSVOL folders were removed, the original history of 24 and links were restored, and gpresult confirmed the original computer policy order. A live read-only SYSVOL mount in the Directory runtime still needs verification.
