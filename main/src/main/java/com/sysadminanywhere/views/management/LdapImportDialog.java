package com.sysadminanywhere.views.management;

import com.sysadminanywhere.service.DirectoryBrowseService.LdapCatalog;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.upload.receivers.MultiFileMemoryBuffer;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

final class LdapImportDialog extends Dialog {
    private final List<LdapImport.Row> rows = new ArrayList<>();
    private final Grid<LdapImport.Row> preview = new Grid<>();
    private final Span status = new Span();

    LdapImportDialog(LdapCatalog catalog, boolean groups, LdapBulkAccounts.Labels labels, Runnable refresh) {
        String prefix = groups ? "import_group_dialog." : "import_user_dialog.";
        setHeaderTitle(labels.text(prefix + "title"));
        setWidth("min(800px, calc(100vw - 32px))");
        status.getElement().setAttribute("role", "status");
        var cancel = new Button(labels.text("common.cancel"), event -> close());
        getFooter().add(cancel);
        LdapImport batch;
        try {
            batch = new LdapImport(catalog, groups);
        } catch (RestClientException ex) {
            add(new Paragraph(labels.text(catalog.errorKey(ex))));
            return;
        }
        add(new Paragraph(labels.text("directory_import.columns", batch.columns())));
        if (groups) {
            add(new Paragraph(labels.text(catalog.provider() + ".import_groups")));
        } else {
            add(new Paragraph(labels.text("directory_import.no_password")));
        }
        var submit = new Button(labels.text(prefix + "import"));
        submit.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        submit.setEnabled(false);
        var undo = new Button(labels.text(prefix + "rollback"));
        undo.setEnabled(false);
        var buffer = new MultiFileMemoryBuffer();
        var upload = DirectoryImport.upload(buffer, preview, submit, labels::text, () -> {
            rows.clear();
            status.setText("");
        });
        preview.addColumn(row -> row.number).setHeader(labels.text(prefix + "row")).setAutoWidth(true);
        preview.addColumn(row -> row.name).setHeader(labels.text(groups ? "common.cn" : "catalog.login")).setAutoWidth(true);
        preview.addColumn(row -> labels.text(row.status)).setHeader(labels.text(prefix + "status")).setAutoWidth(true);
        preview.addColumn(row -> row.error == null ? "" : labels.text(row.error))
                .setHeader(labels.text(prefix + "error")).setFlexGrow(1);
        preview.addThemeVariants(com.vaadin.flow.component.grid.GridVariant.LUMO_WRAP_CELL_CONTENT);
        preview.setHeight("240px");
        preview.setVisible(false);
        upload.addSucceededListener(event -> {
            submit.setEnabled(false);
            rows.clear();
            preview.setVisible(false);
            try (var input = buffer.getInputStream(event.getFileName())) {
                rows.addAll(batch.parse(event.getFileName(), input));
                preview.setItems(rows);
                preview.setVisible(!rows.isEmpty());
                submit.setEnabled(rows.stream().anyMatch(LdapImport.Row::ready));
                status.setText(rows.isEmpty() ? labels.text("directory_import.bad_file") : "");
            } catch (IOException | UncheckedIOException | IllegalArgumentException ex) {
                status.setText(labels.text("directory_import.bad_file"));
            }
        });
        submit.addClickListener(event -> {
            submit.setEnabled(false);
            int created = 0;
            for (var row : rows) if (batch.submit(row)) created++;
            preview.getDataProvider().refreshAll();
            undo.setEnabled(batch.pending() > 0);
            status.setText(labels.text(prefix + "result", created, rows.size() - created));
            refresh.run();
        });
        undo.addClickListener(event -> {
            var confirm = new ConfirmDialog();
            confirm.setHeader(labels.text(prefix + "rollback"));
            confirm.setText(labels.text(prefix + "rollback_confirm", batch.pending()));
            confirm.setCancelable(true);
            confirm.setCancelText(labels.text("common.cancel"));
            confirm.setConfirmText(labels.text(prefix + "rollback"));
            confirm.addConfirmListener(ignored -> {
                batch.rollback();
                preview.getDataProvider().refreshAll();
                undo.setEnabled(batch.pending() > 0);
                status.setText(batch.pending() == 0 ? labels.text(prefix + "rollback_done")
                        : labels.text("directory_import.rollback_pending", batch.pending()));
                refresh.run();
            });
            confirm.open();
        });
        add(upload, preview, status);
        getFooter().add(undo, submit);
    }
}
