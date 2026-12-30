package com.sysadminanywhere.views.management.users;

import com.sysadminanywhere.common.directory.model.UserEntry;
import com.sysadminanywhere.control.MemberOf;
import com.sysadminanywhere.control.MenuControl;
import com.sysadminanywhere.domain.MenuHelper;
import com.sysadminanywhere.security.UiAuthorization;
import com.sysadminanywhere.service.DirectoryBrowseService;
import com.vaadin.flow.component.html.Span;
import org.springframework.web.client.RestClientException;
import com.sysadminanywhere.service.LocaleService;
import com.sysadminanywhere.service.UsersService;
import com.sysadminanywhere.views.management.DirectoryReturn;
import com.sysadminanywhere.views.management.DirectoryList;
import com.vaadin.flow.router.*;
import org.springframework.context.MessageSource;
import com.vaadin.flow.component.avatar.Avatar;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.card.Card;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dependency.Uses;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.html.*;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.listbox.ListBox;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.menubar.MenuBarVariant;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.server.StreamResource;
import com.vaadin.flow.component.dialog.Dialog;
import jakarta.annotation.security.RolesAllowed;

import java.io.ByteArrayInputStream;

@RolesAllowed({"ADMIN", "READER"})
@Route(value = "management/users/:id?/details")
@Uses(Upload.class)
@Uses(Icon.class)
@Uses(ListBox.class)
public class UserDetailsView extends Div implements BeforeEnterObserver, MenuControl, HasDynamicTitle {

    private String id;
    private QueryParameters back = QueryParameters.empty();
    private final UsersService usersService;
    private final MessageSource messageSource;
    private final LocaleService localeService;
    UserEntry user;

    H3 lblName = new H3();
    H5 lblDescription = new H5();
    Avatar avatar = new Avatar();
    MemberOf memberOf;

    Binder<UserEntry> binder = new Binder<>(UserEntry.class);

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        back = DirectoryReturn.listParameters(event.getLocation().getQueryParameters());
        id = event.getRouteParameters().get("id")
                .map(segment -> org.springframework.web.util.UriUtils.decode(segment, java.nio.charset.StandardCharsets.UTF_8))
                .orElse(null);

        updateView();
    }

    private Runnable updateRunnable() {
        return new Runnable() {
            @Override
            public void run() {
                updateView();
            }
        };
    }

    private String getMessage(String key) {
        return messageSource.getMessage(key, null, localeService.getCurrentLocale());
    }

    private final VerticalLayout verticalLayout = new VerticalLayout();
    private final Span loadError = new Span();
    private final MenuBar menuBar = new MenuBar();

    private void updateView() {
        if (id == null) return;
        String error = null;
        try {
            user = usersService.getByCN(id);

            if (user != null && user.getCn() != null && !user.getCn().isBlank()) {
                binder.readBean(user);

                lblName.setText(user.getCn());
                lblDescription.setText(DirectoryList.valueOrUnknown(user.getDescription(), getMessage("catalog.unknown")));

                avatar.setName(user.getName());
                avatar.setImageResource(null);
                if (user.getJpegPhoto() != null) {
                    StreamResource resource = new StreamResource("profile-pic",
                            () -> new ByteArrayInputStream(user.getJpegPhoto()));
                    avatar.setImageResource(resource);
                }

                memberOf.updateByDn(usersService.getLdapService(), user.getDistinguishedName());
            } else {
                user = null;
                error = "catalog.missing";
            }
        } catch (RestClientException exception) {
            user = null;
            error = DirectoryBrowseService.directoryErrorKey(exception, "directory.unavailable");
        }
        verticalLayout.setVisible(error == null);
        loadError.setVisible(error != null);
        if (error != null) loadError.setText(getMessage(error));
        getMenu();
    }

    public UserDetailsView(UsersService usersService, MessageSource messageSource, LocaleService localeService) {
        this.usersService = usersService;
        this.messageSource = messageSource;
        this.localeService = localeService;

        memberOf = new MemberOf(messageSource, localeService);

        addClassName("users-view");

        loadError.getElement().setAttribute("role", "alert");
        loadError.addClassName("directory-load-error");
        loadError.setVisible(false);
        verticalLayout.setWidthFull();

        lblName.setText(getMessage("common.name"));
        lblName.setWidth("100%");

        lblDescription.setText(getMessage("common.description"));
        lblDescription.setWidth("100%");

        avatar.setThemeName("xlarge");

        add(loadError, verticalLayout);


        VerticalLayout verticalLayout2 = new VerticalLayout(lblName, lblDescription);
        verticalLayout2.setWidth("70%");

        HorizontalLayout horizontalLayout = new HorizontalLayout();
        horizontalLayout.setWidthFull();
        horizontalLayout.setAlignItems(FlexComponent.Alignment.CENTER);

        horizontalLayout.add(avatar, verticalLayout2);

        verticalLayout.add(horizontalLayout);

        FormLayout formLayout = new FormLayout();

        TextField txtDisplayName = new TextField(getMessage("update_user_dialog.display_name"));
        txtDisplayName.setReadOnly(true);
        binder.bind(txtDisplayName, UserEntry::getDisplayName, null);

        TextField txtCompany = new TextField(getMessage("update_user_dialog.company"));
        txtCompany.setReadOnly(true);
        binder.bind(txtCompany, UserEntry::getCompany, null);

        TextField txtTitle = new TextField(getMessage("update_user_dialog.job_title"));
        txtTitle.setReadOnly(true);
        binder.bind(txtTitle, UserEntry::getTitle, null);

        TextField txtEmail = new TextField(getMessage("update_user_dialog.email"));
        txtEmail.setReadOnly(true);
        binder.bind(txtEmail, UserEntry::getEmailAddress, null);

        TextField txtMobilePhone = new TextField(getMessage("update_user_dialog.mobile_phone"));
        txtMobilePhone.setReadOnly(true);
        binder.bind(txtMobilePhone, UserEntry::getMobilePhone, null);

        TextField txtOfficePhone = new TextField(getMessage("update_user_dialog.office_phone"));
        txtOfficePhone.setReadOnly(true);
        binder.bind(txtOfficePhone, UserEntry::getOfficePhone, null);

        TextField txtHomePhone = new TextField(getMessage("update_user_dialog.home_phone"));
        txtHomePhone.setReadOnly(true);
        binder.bind(txtHomePhone, UserEntry::getHomePhone, null);

        formLayout.add(txtDisplayName, txtCompany, txtTitle, txtEmail, txtMobilePhone, txtOfficePhone, txtHomePhone);

        verticalLayout.add(formLayout);

        Card card = new Card();
        card.add(memberOf);
        verticalLayout.add(card);
    }

    private ConfirmDialog deleteDialog() {
        ConfirmDialog dialog = new ConfirmDialog();
        dialog.setHeader(getMessage("common.delete"));
        dialog.setText(getMessage("common.delete_user_confirmation"));

        dialog.setCancelable(true);

        dialog.setConfirmText(getMessage("common.delete"));
        dialog.setConfirmButtonTheme("error primary");

        dialog.addConfirmListener(item -> {
            usersService.delete(user.getDistinguishedName());
            dialog.getUI().ifPresent(ui ->
                    ui.getPage().getHistory().back());
        });

        return dialog;
    }

    private Dialog updateDialog() {
        return new UpdateUserDialog(usersService, user, messageSource, localeService, updateRunnable());
    }

    private Dialog updatePhotoDialog() {
        return new UpdateUserPhotoDialog(usersService, user, messageSource, localeService, updateRunnable());
    }

    private Dialog resetPasswordForm() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(getMessage("user_details_view.reset_password"));
        dialog.setWidth("min(500px, calc(100vw - 32px))");

        FormLayout formLayout = new FormLayout();

        PasswordField txtPassword = new PasswordField(getMessage("user_details_view.new_password"));
        formLayout.setColspan(txtPassword, 2);

        formLayout.add(txtPassword);
        dialog.add(formLayout);

        Button saveButton = new com.vaadin.flow.component.button.Button(getMessage("common.save"), e -> {
            UserEntry entry = user;

            try {
                usersService.resetPassword(entry, txtPassword.getValue());
                updateView();

                Notification notification = Notification.show(getMessage("user_details_view.password_reset"));
                notification.addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification notification = Notification.show(ex.getMessage());
                notification.addThemeVariants(NotificationVariant.LUMO_ERROR);
            }

            dialog.close();
        });

        saveButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        com.vaadin.flow.component.button.Button cancelButton = new Button(getMessage("common.cancel"), e -> dialog.close());

        dialog.getFooter().add(cancelButton);
        dialog.getFooter().add(saveButton);

        return dialog;
    }

    private Dialog optionsForm() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(getMessage("user_details_view.user_options"));
        dialog.setWidth("min(600px, calc(100vw - 32px))");

        FormLayout formLayout = new FormLayout();

        VerticalLayout checkboxGroup = new VerticalLayout();
        formLayout.setColspan(checkboxGroup, 2);

        boolean mustChangePassword = user != null
                && user.getPwdLastSet() != null
                && user.isUserMustChangePassword();
        boolean cannotChangePassword = user != null && user.isUserCannotChangePassword();
        boolean passwordNeverExpires = user != null && user.isNeverExpires();
        boolean accountDisabled = user != null && user.isDisabled();

        Checkbox chkUserMustChangePassword = new Checkbox(getMessage("user_details_view.user_must_change_password"));
        chkUserMustChangePassword.setValue(mustChangePassword);

        Checkbox chkUserCannotChangePassword = new Checkbox(getMessage("user_details_view.user_cannot_change_password"));
        chkUserCannotChangePassword.setValue(cannotChangePassword);

        Checkbox chkPasswordNeverExpires = new Checkbox(getMessage("user_details_view.password_never_expires"));
        chkPasswordNeverExpires.setValue(passwordNeverExpires);

        Checkbox chkAccountDisabled = new Checkbox(getMessage("user_details_view.account_disabled"));
        chkAccountDisabled.setValue(accountDisabled);

        if (mustChangePassword && !passwordNeverExpires) {
            chkPasswordNeverExpires.setEnabled(false);
        } else if (passwordNeverExpires && !mustChangePassword) {
            chkUserMustChangePassword.setEnabled(false);
        }

        checkboxGroup.add(chkUserMustChangePassword, chkUserCannotChangePassword, chkPasswordNeverExpires, chkAccountDisabled);

        chkUserMustChangePassword.addValueChangeListener(event -> {
            if (chkUserMustChangePassword.getValue()) {
                chkPasswordNeverExpires.setEnabled(false);
                chkPasswordNeverExpires.setValue(false);
            } else {
                chkPasswordNeverExpires.setEnabled(true);
            }
        });

        chkPasswordNeverExpires.addValueChangeListener(event -> {
            if (chkPasswordNeverExpires.getValue()) {
                chkUserMustChangePassword.setEnabled(false);
                chkUserMustChangePassword.setValue(false);
            } else {
                chkUserMustChangePassword.setEnabled(true);
            }
        });

        formLayout.add(checkboxGroup);
        dialog.add(formLayout);

        Button saveButton = new com.vaadin.flow.component.button.Button(getMessage("common.save"), e -> {
            try {
                usersService.changeUserAccountControl(
                        user,
                        chkUserCannotChangePassword.getValue(),
                        chkPasswordNeverExpires.getValue(),
                        chkAccountDisabled.getValue(),
                        chkUserMustChangePassword.getValue());

                updateView();

                Notification notification = Notification.show(getMessage("user_details_view.options_changed"));
                notification.addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                dialog.close();
            } catch (Exception ex) {
                String message = ex.getMessage() == null || ex.getMessage().isBlank()
                        ? getMessage("common.error")
                        : ex.getMessage();
                Notification notification = Notification.show(message);
                notification.addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        saveButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        com.vaadin.flow.component.button.Button cancelButton = new Button(getMessage("common.cancel"), e -> dialog.close());

        dialog.getFooter().add(cancelButton);
        dialog.getFooter().add(saveButton);

        return dialog;
    }

    @Override
    public MenuBar getMenu() {
        menuBar.removeAll();
        menuBar.setI18n(new MenuBar.MenuBarI18n().setMoreOptions(getMessage("common.more_options")));
        menuBar.addItem(getMessage("users_view.title"),
                event -> getUI().ifPresent(ui -> ui.navigate(UsersView.ROUTE, back)));
        boolean admin = UiAuthorization.isAdmin() && !loadError.isVisible();
        if (admin) {
            MenuHelper.createIconItem(menuBar, "/icons/pencil.svg", getMessage("common.edit"), event -> updateDialog().open());
        }
        MenuHelper.createIconItem(menuBar, "/icons/refresh.svg", getMessage("common.refresh"), event -> updateView());
        if (!admin) return menuBar;
        MenuHelper.createIconItem(menuBar, "/icons/portrait.svg", getMessage("user_details_view.photo"), event -> {
            updatePhotoDialog().open();
        });
        MenuHelper.createIconItem(menuBar, "/icons/options.svg", getMessage("user_details_view.options"), event -> {
            optionsForm().open();
        });
        MenuHelper.createIconItem(menuBar, "/icons/password.svg", getMessage("user_details_view.reset_password_menu"), event -> {
            resetPasswordForm().open();
        });
        MenuHelper.createIconItem(menuBar, "/icons/password.svg",
                getMessage("user_details_view.unlock"), event -> {
                    try {
                        usersService.unlock(user);
                        Notification.show(getMessage("user_details_view.unlocked"))
                                .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                    } catch (Exception exception) {
                        Notification.show(getMessage("user_details_view.unlock_failed"))
                                .addThemeVariants(NotificationVariant.LUMO_ERROR);
                    }
                });
        MenuHelper.createIconItem(menuBar, "/icons/trash.svg", getMessage("user_details_view.delete"), event -> {
            deleteDialog().open();
        });

        menuBar.addThemeVariants(MenuBarVariant.LUMO_END_ALIGNED);

        return menuBar;
    }

    public String getPageTitle() {
        return getMessage("user_details_view.title");
    }
}
