package com.sysadminanywhere.views.management.groups;

import com.sysadminanywhere.common.directory.model.GroupEntry;
import com.sysadminanywhere.service.GroupsService;
import com.sysadminanywhere.service.LocaleService;
import org.springframework.context.MessageSource;

import java.util.Objects;
import com.vaadin.flow.component.button.Button;
import com.sysadminanywhere.views.management.DirectoryEditor;
import org.springframework.beans.BeanUtils;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.textfield.TextField;

public class UpdateGroupDialog extends Dialog {

    private final GroupsService groupsService;
    private final GroupEntry group;
    private final MessageSource messageSource;
    private final LocaleService localeService;

    public UpdateGroupDialog(GroupsService groupsService, GroupEntry groupEntry, MessageSource messageSource, LocaleService localeService, Runnable updateView) {
        this.groupsService = groupsService;
        this.group = groupEntry;
        this.messageSource = messageSource;
        this.localeService = localeService;

        FormLayout formLayout = new FormLayout();

        TextField txtDescription = new TextField(getMessage("update_group_dialog.description"));
        txtDescription.setValue(Objects.toString(group.getDescription(), ""));
        formLayout.setColspan(txtDescription, 2);

        formLayout.add(txtDescription);
        add(formLayout);

        var saveError = DirectoryEditor.configure(this, true, group.getCn(), this::getMessage);

        Button saveButton = new com.vaadin.flow.component.button.Button(getMessage("common.save"), e -> {
            var entry = new GroupEntry();
            BeanUtils.copyProperties(group, entry);
            entry.setDescription(txtDescription.getValue());

            try {
                groupsService.update(entry);
                BeanUtils.copyProperties(entry, group);
                updateView.run();

                Notification notification = Notification.show(getMessage("update_group_dialog.group_updated"));
                notification.addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                saveError.setText(ex.getMessage() == null ? getMessage("common.error") : ex.getMessage());
                saveError.setVisible(true);
                return;
            }

            close();
        });

        DirectoryEditor.footer(this, saveButton, this::getMessage);
    }

    private String getMessage(String key) {
        return messageSource.getMessage(key, null, localeService.getCurrentLocale());
    }

}
