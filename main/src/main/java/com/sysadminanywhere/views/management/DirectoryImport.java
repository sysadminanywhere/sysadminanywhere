package com.sysadminanywhere.views.management;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.component.upload.UploadI18N;
import com.vaadin.flow.component.upload.receivers.MultiFileMemoryBuffer;

import java.util.function.Function;

public final class DirectoryImport {
    private DirectoryImport() {}

    public static Upload upload(MultiFileMemoryBuffer buffer, Grid<?> preview, Button submit,
                                Function<String, String> text, Runnable clearRecords) {
        var upload = new Upload(buffer);
        // Each preview and its submit command belong to a single file.
        upload.setMaxFiles(1);
        upload.setI18n(new UploadI18N().setFile(new UploadI18N.File()
                .setRemove(text.apply("directory_import.remove"))
                .setStart(text.apply("directory_import.start"))
                .setRetry(text.apply("directory_import.retry"))));
        upload.addFileRemovedListener(event -> {
            submit.setEnabled(false);
            preview.setVisible(false);
            preview.setItems(java.util.List.of());
            clearRecords.run();
        });
        upload.setAcceptedFileTypes("text/csv", ".csv", ".xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        upload.setUploadButton(new Button(text.apply("directory_import.choose")));
        upload.setDropLabel(new Span(text.apply("directory_import.drop")));
        preview.getElement().setAttribute("aria-label", text.apply("directory_import.preview"));
        return upload;
    }
}
