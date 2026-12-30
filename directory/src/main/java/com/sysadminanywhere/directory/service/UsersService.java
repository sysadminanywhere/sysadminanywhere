package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.model.UserAccountControls;
import com.sysadminanywhere.common.directory.model.UserEntry;
import com.sysadminanywhere.common.directory.dto.AddUserDto;
import com.sysadminanywhere.common.directory.dto.BulkOperationResult;
import com.sysadminanywhere.common.directory.dto.OrganizationEmployee;
import lombok.Getter;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.apache.directory.api.ldap.model.entry.Entry;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.apache.directory.api.ldap.model.exception.LdapInvalidDnException;
import org.apache.directory.api.ldap.model.message.ModifyRequestImpl;
import org.apache.directory.api.ldap.model.name.Dn;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.ArrayList;
import java.util.Optional;

@Slf4j
@Service
public class UsersService {

    @Getter
    private final LdapService ldapService;

    ResolveService<UserEntry> resolveService = new ResolveService<>(UserEntry.class);

    public UsersService(LdapService ldapService) {
        this.ldapService = ldapService;
    }

    public List<OrganizationEmployee> getOrganization() {
        return getAll("", "objectGUID", "distinguishedName", "cn", "displayName", "sAMAccountName",
                "title", "department", "c", "physicalDeliveryOfficeName", "manager", "userAccountControl")
                .stream()
                .map(user -> new OrganizationEmployee(user.getObjectGUID(), user.getDistinguishedName(), user.getCn(),
                        user.getDisplayName(), user.getSamAccountName(), user.getTitle(), user.getDepartment(),
                        user.getCountry(), user.getOffice(), user.getManager(), user.isDisabled()))
                .toList();
    }

    /**
     * Получение всех пользователей с постраничным выводом и фильтрацией
     */
    @SneakyThrows
    public Page<UserEntry> getAll(@ParameterObject Pageable pageable, String filters, String... attributes) {
        try {
            Page<Entry> result = ldapService.searchPage("(&(objectClass=user)(objectCategory=person)" + filters + ")", pageable.getSort(), pageable, attributes);
            log.info("Retrieved users page with filters");
            return resolveService.getADPage(result);
        } catch (Exception e) {
            log.error("Error retrieving users page: {}", e.getMessage());
            throw e;
        }
    }

    /**
     * Получение всех пользователей без постраничного вывода
     */
    public List<UserEntry> getAll(String filters, String... attributes) {
        try {
            List<Entry> result = ldapService.searchWithAttributes("(&(objectClass=user)(objectCategory=person)" + filters + ")", attributes);
            log.info("Retrieved users list with filters");
            return resolveService.getADList(result);
        } catch (Exception e) {
            log.error("Error retrieving users list: {}", e.getMessage());
            throw e;
        }
    }

    /**
     * Получение пользователя по CN (Common Name)
     */
    public UserEntry getByCN(String cn) {
        try {
            List<Entry> result = ldapService.search("(&(objectClass=user)(objectCategory=person)(cn=" + cn + "))");
            Optional<Entry> entry = result.stream().findFirst();

            if (entry.isPresent()) {
                log.info("Retrieved user by CN: {}", cn);
                return resolveService.getADValue(entry.get());
            } else {
                log.warn("User not found by CN: {}", cn);
                return null;
            }
        } catch (Exception e) {
            log.error("Error retrieving user by CN {}: {}", cn, e.getMessage());
            throw e;
        }
    }

    private static void addOptional(Entry entry, String attribute, String value) throws LdapException {
        if (value != null && !value.isBlank()) entry.add(attribute, value);
    }

    @SneakyThrows
    public UserEntry add(AddUserDto user) {
        String cn = user.getCn();
        String account = user.getSamAccountName();
        if (account == null || account.isBlank()) account = cn;
        String parent = user.getDistinguishedName();
        if (parent == null || parent.isEmpty()) parent = ldapService.getUsersContainer();
        String dn = "cn=" + javax.naming.ldap.Rdn.escapeValue(cn) + "," + parent;
        try {
            Entry entry = new DefaultEntry(
                    dn,
                    "displayName", user.getDisplayName(),
                    "givenName", user.getFirstName(),
                    "sn", user.getLastName(),
                    "sAMAccountName", account,
                    "userPrincipalName", account + "@" + ldapService.getDomainName(),
                    "objectClass:user",
                    "objectClass:person",
                    "cn", cn
            );
            entry.add("unicodePwd", encodeAdPassword(user.getPassword()));
            addOptional(entry, "initials", user.getInitials());
            addOptional(entry, "company", user.getCompany());
            addOptional(entry, "department", user.getDepartment());
            addOptional(entry, "title", user.getTitle());
            addOptional(entry, "description", user.getDescription());

            ldapService.add(entry);
            UserEntry newUser = resolveService.getADValue(ldapService.requireEntry(entry.getDn()));
            newUser.setUserAccountControl(newUser.getUserAccountControl() & ~UserAccountControls.PASSWD_NOTREQD.getValue());
            changeUserAccountControl(newUser, user.isCannotChangePassword(), user.isPasswordNeverExpires(),
                    user.isAccountDisabled(), user.isMustChangePassword());

            log.info("User created: {}", cn);
            return newUser;
        } catch (Exception e) {
            log.error("Error creating user {}: {}", cn, e.getMessage());
            throw e;
        }
    }

    /**
     * Изменение параметров учетной записи пользователя
     */
    public void changeUserAccountControl(UserEntry user, boolean isCannotChangePassword, boolean isPasswordNeverExpires, boolean isAccountDisabled, boolean isMustChangePassword) {
        try {
            int userAccountControl = user.getUserAccountControl();

            if (isCannotChangePassword)
                userAccountControl = userAccountControl | UserAccountControls.PASSWD_CANT_CHANGE.getValue();
            else
                userAccountControl = userAccountControl & ~UserAccountControls.PASSWD_CANT_CHANGE.getValue();

            if (isPasswordNeverExpires)
                userAccountControl = userAccountControl | UserAccountControls.DONT_EXPIRE_PASSWD.getValue();
            else
                userAccountControl = userAccountControl & ~UserAccountControls.DONT_EXPIRE_PASSWD.getValue();

            if (isAccountDisabled)
                userAccountControl = userAccountControl | UserAccountControls.ACCOUNTDISABLE.getValue();
            else
                userAccountControl = userAccountControl & ~UserAccountControls.ACCOUNTDISABLE.getValue();

            ldapService.updateProperty(user.getDistinguishedName(), "userAccountControl", String.valueOf(userAccountControl));

            if (isMustChangePassword)
                MustChangePasswordAsync(user);

            log.info("User account control updated for: {}", user.getDistinguishedName());
        } catch (Exception e) {
            log.error("Error changing user account control for {}: {}", user.getDistinguishedName(), e.getMessage());
            throw e;
        }
    }

    public BulkOperationResult bulkChangeAccountStatus(List<String> distinguishedNames, boolean disabled) {
        int updated = 0;
        List<String> failures = new ArrayList<>();

        for (String distinguishedName : distinguishedNames) {
            try {
                List<Entry> entries = ldapService.search(new Dn(distinguishedName), "(&(objectClass=user)(objectCategory=person))",
                        org.apache.directory.api.ldap.model.message.SearchScope.OBJECT);
                if (entries == null || entries.isEmpty() || entries.get(0).get("useraccountcontrol") == null) {
                    failures.add(distinguishedName);
                    continue;
                }

                int current = Integer.parseInt(entries.get(0).get("useraccountcontrol").getString());
                int next = disabled
                        ? current | UserAccountControls.ACCOUNTDISABLE.getValue()
                        : current & ~UserAccountControls.ACCOUNTDISABLE.getValue();
                if (ldapService.updateAccountControl(entries.getFirst(), current, next)) {
                    updated++;
                } else {
                    failures.add(distinguishedName);
                }
            } catch (Exception exception) {
                log.warn("Bulk account status update failed for {}: {}", distinguishedName, exception.getMessage());
                failures.add(distinguishedName);
            }
        }

        return new BulkOperationResult(updated, failures);
    }

    public BulkOperationResult bulkDelete(List<String> distinguishedNames) {
        int updated = 0;
        List<String> failures = new ArrayList<>();
        for (String distinguishedName : distinguishedNames) {
            try {
                delete(distinguishedName);
                updated++;
            } catch (Exception exception) {
                failures.add(distinguishedName);
            }
        }
        return new BulkOperationResult(updated, failures);
    }

    /**
     * Установка флага обязательной смены пароля
     */
    private void MustChangePasswordAsync(UserEntry user) {
        ldapService.updateProperty(user.getDistinguishedName(), "pwdlastset", "0");
    }

    /**
     * Обновление пользователя
     */
    @SneakyThrows
    public UserEntry update(UserEntry user) {
        try {
            Entry entry = resolveService.getEntry(user);
            Entry oldEntry = resolveService.getEntry(getByCN(user.getCn()));

            ldapService.update(resolveService.getModifyRequest(entry, oldEntry));
            log.info("User updated: {}", user.getDistinguishedName());
            return getByCN(user.getCn());
        } catch (Exception e) {
            log.error("Error updating user {}: {}", user.getDistinguishedName(), e.getMessage());
            throw e;
        }
    }

    /**
     * Удаление пользователя
     */
    @SneakyThrows
    public void delete(String distinguishedName) {
        try {
            Entry entry = new DefaultEntry(distinguishedName);
            ldapService.delete(entry);
            log.info("User deleted: {}", distinguishedName);
        } catch (Exception e) {
            log.error("Error deleting user {}: {}", distinguishedName, e.getMessage());
            throw e;
        }
    }

    /**
     * Получение параметров управления учетной записью
     */
    public UserAccountControls getUserControl(int userAccountControl) {
        return UserAccountControls.fromValue(userAccountControl);
    }

    /**
     * Получение контейнера пользователей по умолчанию
     */
    public String getDefaultContainer() {
        return ldapService.getUsersContainer();
    }

    public void unlock(String distinguishedName) throws LdapException {
        ldapService.unlockUser(distinguishedName);
    }

    /**
     * Сброс пароля пользователя
     */
    public void resetPassword(String distinguishedName, String password) {
        try {
            var request = new ModifyRequestImpl();
            request.setName(new Dn(distinguishedName));
            request.replace("unicodePwd", encodeAdPassword(password));
            ldapService.updateAdPassword(request);
            ldapService.updateProperty(distinguishedName, "pwdLastSet", "0");
            log.info("Password reset for user: {}", distinguishedName);
        } catch (LdapInvalidDnException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid user DN", exception);
        } catch (Exception e) {
            log.error("Error resetting password for {}: {}", distinguishedName, e.getMessage());
            throw e;
        }
    }

    static byte[] encodeAdPassword(String password) {
        return ("\"" + password + "\"").getBytes(StandardCharsets.UTF_16LE);
    }

}
