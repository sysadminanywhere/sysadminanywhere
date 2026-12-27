package com.sysadminanywhere.views.management.groups;

import com.sysadminanywhere.control.MemberOf;
import com.sysadminanywhere.control.Members;
import com.sysadminanywhere.control.MenuControl;
import com.sysadminanywhere.security.UiAuthorization;
import com.sysadminanywhere.domain.MenuHelper;
import com.sysadminanywhere.common.directory.model.GroupEntry;
import com.sysadminanywhere.service.GroupsService;
import com.sysadminanywhere.service.LocaleService;
import org.springframework.context.MessageSource;
import com.vaadin.flow.component.card.Card;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dependency.Uses;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.H5;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.listbox.ListBox;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.menubar.MenuBarVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.QueryParameters;
import com.sysadminanywhere.views.management.DirectoryReturn;
import jakarta.annotation.security.RolesAllowed;

@RolesAllowed({"ADMIN", "READER"})
@Route(value = "management/groups/:id?/details")
@Uses(Icon.class)
@Uses(ListBox.class)
@Uses(TabSheet.class)
public class GroupDetailsView extends Div implements BeforeEnterObserver, MenuControl, HasDynamicTitle {

    private String id;
    private QueryParameters back = QueryParameters.empty();
    private final GroupsService groupsService;
    private final MessageSource messageSource;
    private final LocaleService localeService;
    private GroupEntry group;

    H3 lblName = new H3();
    H5 lblDescription = new H5();
    MemberOf memberOf;
    Members members;

    Binder<GroupEntry> binder = new Binder<>(GroupEntry.class);

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        back = DirectoryReturn.listParameters(event.getLocation().getQueryParameters());
        id = event.getRouteParameters().get("id").
                orElse(null);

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

    private void updateView() {
        if (id != null) {
            group = groupsService.getByCN(id);

            if (group != null) {
                binder.readBean(group);

                lblName.setText(group.getCn());
                lblDescription.setText(group.getDescription());

                memberOf.update(groupsService.getLdapService(), id);
                members.update(group.getCn(), group.getMembers());
            }
        }
    }

    public GroupDetailsView(GroupsService groupsService, MessageSource messageSource, LocaleService localeService) {
        this.groupsService = groupsService;
        this.messageSource = messageSource;
        this.localeService = localeService;

        memberOf = new MemberOf(messageSource, localeService);
        members = new Members(messageSource, localeService);

        addClassName("users-view");

        VerticalLayout verticalLayout = new VerticalLayout();
        verticalLayout.setWidthFull();

        lblName.setText(getMessage("common.name"));
        lblName.setWidth("100%");

        lblDescription.setText(getMessage("common.description"));
        lblDescription.setWidth("100%");

        add(verticalLayout);

        VerticalLayout verticalLayout2 = new VerticalLayout(lblName, lblDescription);
        verticalLayout2.setWidth("70%");

        HorizontalLayout horizontalLayout = new HorizontalLayout();
        horizontalLayout.setWidthFull();
        horizontalLayout.setAlignItems(FlexComponent.Alignment.CENTER);

        horizontalLayout.add(verticalLayout2);

        verticalLayout.add(horizontalLayout);

        FormLayout formLayout = new FormLayout();

        TextField txtGroupType = new TextField(getMessage("group_details_view.group_type"));
        binder.bind(txtGroupType, GroupEntry::getADGroupType, null);
        txtGroupType.setReadOnly(true);

        formLayout.add(txtGroupType);

        verticalLayout.add(formLayout);

        Card card = new Card();
        card.add(memberOf);
        verticalLayout.add(card, members);
    }

    private ConfirmDialog deleteDialog() {
        ConfirmDialog dialog = new ConfirmDialog();
        dialog.setHeader(getMessage("common.delete"));
        dialog.setText(getMessage("common.delete_group_confirmation"));

        dialog.setCancelable(true);

        dialog.setConfirmText(getMessage("common.delete"));
        dialog.setConfirmButtonTheme("error primary");

        dialog.addConfirmListener(item -> {
            groupsService.delete(group.getDistinguishedName());
            dialog.getUI().ifPresent(ui ->
                    ui.getPage().getHistory().back());
        });

        return dialog;
    }

    private Dialog updateDialog() {
        return new UpdateGroupDialog(groupsService, group, messageSource, localeService, updateRunnable());
    }

    @Override
    public MenuBar getMenu() {
        MenuBar menuBar = new MenuBar();
        menuBar.addItem(getMessage("groups_view.title"),
                event -> getUI().ifPresent(ui -> ui.navigate(GroupsView.ROUTE, back)));
        boolean admin = UiAuthorization.isAdmin();
        if (admin) {
            MenuHelper.createIconItem(menuBar, "/icons/pencil.svg", getMessage("common.edit"), event -> updateDialog().open());
        }
        MenuHelper.createIconItem(menuBar, "/icons/refresh.svg", getMessage("common.refresh"), event -> {
            updateView();
            if (group == null) getUI().ifPresent(ui -> ui.navigate(GroupsView.ROUTE, back));
        });
        if (!admin) return menuBar;
        MenuHelper.createIconItem(menuBar, "/icons/trash.svg", getMessage("group_details_view.delete"), event -> {
            deleteDialog().open();
        });

        menuBar.addThemeVariants(MenuBarVariant.LUMO_END_ALIGNED);

        return menuBar;
    }

    public String getPageTitle() {
        return getMessage("group_details_view.title");
    }

}
