package com.sysadminanywhere.views.management.printers;

import com.sysadminanywhere.domain.MenuHelper;
import com.sysadminanywhere.common.directory.dto.PrinterMetadata;
import com.sysadminanywhere.common.directory.model.PrinterEntry;
import com.sysadminanywhere.service.LocaleService;
import com.sysadminanywhere.service.PrintersService;
import com.sysadminanywhere.security.UiAuthorization;
import org.springframework.context.MessageSource;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.dependency.Uses;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.H5;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.menubar.MenuBarVariant;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.web.client.RestClientException;

import java.util.Objects;

@RolesAllowed({"ADMIN", "READER"})
@PageTitle("Printer details")
@Route(value = "management/printers/:id?/details")
@Uses(Icon.class)
public class PrinterDetailsView extends Div implements BeforeEnterObserver {

    private String id;
    private final PrintersService printersService;
    private final MessageSource messageSource;
    private final LocaleService localeService;
    PrinterEntry printer;

    H3 lblName = new H3();
    H5 lblDescription = new H5();
    H5 lblLocation = new H5();

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        id = event.getRouteParameters().get("id").
                orElse(null);

        if (id != null) {
            printer = printersService.getByCN(id);

            if (printer != null) {
                lblName.setText(printer.getCn());
                lblDescription.setText(printer.getDescription());
                lblLocation.setText(printer.getLocation());
            }
        }
    }

    public PrinterDetailsView(PrintersService printersService, MessageSource messageSource, LocaleService localeService) {
        this.printersService = printersService;
        this.messageSource = messageSource;
        this.localeService = localeService;

        addClassName("users-view");

        VerticalLayout verticalLayout = new VerticalLayout();
        verticalLayout.setWidthFull();

        lblName.setText(getMessage("common.name"));
        lblName.setWidth("100%");

        lblDescription.setText(getMessage("common.description"));
        lblDescription.setWidth("100%");

        add(verticalLayout);

        MenuBar menuBar = new MenuBar();
        menuBar.addThemeVariants(MenuBarVariant.LUMO_END_ALIGNED);

        MenuHelper.createIconItem(menuBar, "/icons/pencil.svg", getMessage("common.edit"), event -> {
            if (printer != null) editMetadata();
        });
        MenuHelper.createIconItem(menuBar, "/icons/trash.svg", getMessage("common.delete"), event -> {
            if (printer != null) deleteDialog().open();
        });

        menuBar.addThemeVariants(MenuBarVariant.LUMO_END_ALIGNED);

        VerticalLayout verticalLayout2 = new VerticalLayout(lblName, lblDescription, lblLocation);
        verticalLayout2.setWidth("70%");

        HorizontalLayout horizontalLayout = new HorizontalLayout();
        horizontalLayout.setWidthFull();
        horizontalLayout.setAlignItems(FlexComponent.Alignment.CENTER);

        HorizontalLayout horizontalLayout2 = UiAuthorization.isAdmin()
                ? new HorizontalLayout(menuBar) : new HorizontalLayout();
        horizontalLayout2.setWidthFull();
        horizontalLayout2.setJustifyContentMode(FlexComponent.JustifyContentMode.END);

        horizontalLayout.add(verticalLayout2, horizontalLayout2);

        verticalLayout.add(horizontalLayout);
    }

    private void editMetadata() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(getMessage("common.edit"));
        TextField description = new TextField(getMessage("common.description"));
        TextField location = new TextField(getMessage("printer_details_view.location"));
        description.setMaxLength(1024);
        location.setMaxLength(1024);
        String oldDescription = Objects.toString(printer.getDescription(), "");
        String oldLocation = Objects.toString(printer.getLocation(), "");
        description.setValue(oldDescription);
        location.setValue(oldLocation);
        dialog.add(new VerticalLayout(description, location));
        dialog.getFooter().add(new Button(getMessage("common.cancel"), event -> dialog.close()));
        dialog.getFooter().add(new Button(getMessage("common.save"), event -> {
            String newDescription = description.getValue();
            String newLocation = location.getValue();
            var change = new PrinterMetadata(newDescription.equals(oldDescription) ? null : newDescription,
                    newLocation.equals(oldLocation) ? null : newLocation);
            try {
                if (change.description() != null || change.location() != null) {
                    printersService.updateMetadata(printer.getDistinguishedName(), change);
                    printer.setDescription(newDescription);
                    printer.setLocation(newLocation);
                    lblDescription.setText(newDescription);
                    lblLocation.setText(newLocation);
                }
                dialog.close();
            } catch (RestClientException exception) {
                Notification.show(getMessage("common.error"));
            }
        }));
        dialog.open();
    }

    private ConfirmDialog deleteDialog() {
        ConfirmDialog dialog = new ConfirmDialog();
        dialog.setHeader(getMessage("common.delete"));
        dialog.setText(getMessage("common.delete_printer_confirmation"));

        dialog.setCancelable(true);

        dialog.setConfirmText(getMessage("common.delete"));
        dialog.setConfirmButtonTheme("error primary");

        dialog.addConfirmListener(item -> {
            printersService.delete(printer.getDistinguishedName());
            dialog.getUI().ifPresent(ui ->
                    ui.getPage().getHistory().back());
        });

        return dialog;
    }

    private String getMessage(String key) {
        return messageSource.getMessage(key, null, localeService.getCurrentLocale());
    }

}
