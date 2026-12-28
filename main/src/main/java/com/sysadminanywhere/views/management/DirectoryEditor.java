package com.sysadminanywhere.views.management;

import com.sysadminanywhere.service.DirectoryBrowseService;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;

import java.util.function.Consumer;
import java.util.function.Function;

public final class DirectoryEditor {
    private DirectoryEditor() {}

    public static String saveErrorMessage(Exception exception, Function<String, String> text) {
        if (exception instanceof IllegalArgumentException && exception.getMessage() != null) {
            return exception.getMessage();
        }
        return text.apply(DirectoryBrowseService.writeErrorKey(exception, "common.error"));
    }

    static Button editButton(String label, Runnable open) {
        var pencil = new SvgIcon("icons/pencil.svg");
        pencil.setSize("1.1rem");
        return new Button(label, pencil, event -> open.run());
    }

    static Runnable afterSave(boolean group, Function<String, String> text, Runnable refresh) {
        return () -> {
            refresh.run();
            String key = group ? "update_group_dialog.group_updated" : "update_user_dialog.user_updated";
            Notification.show(text.apply(key)).addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        };
    }

    public static Span configure(Dialog dialog, boolean group, String name, Function<String, String> text) {
        String title = text.apply(group ? "update_group_dialog.title" : "update_user_dialog.title");
        dialog.setHeaderTitle(name == null || name.isBlank() ? title : title + " — " + name);
        dialog.setWidth("min(800px, calc(100vw - 32px))");
        var error = new Span();
        error.addClassName("dialog-save-error");
        error.getElement().setAttribute("role", "alert");
        error.setVisible(false);
        dialog.add(error);
        return error;
    }

    public static void footer(Dialog dialog, Button save, Function<String, String> text) {
        save.setText(text.apply("common.save"));
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button(text.apply("common.cancel"), event -> dialog.close()), save);
    }

    static Dialog form(boolean group, String name, Component content, Function<String, String> text,
                       Consumer<Span> operation) {
        var dialog = new Dialog();
        dialog.add(content);
        var error = configure(dialog, group, name, text);
        footer(dialog, new Button("", event -> {
            error.setVisible(false);
            operation.accept(error);
            if (!error.isVisible()) dialog.close();
        }), text);
        return dialog;
    }
}
