//
// $Id$

package client.support;

import java.util.List;

import com.google.gwt.core.client.GWT;
import com.google.gwt.event.dom.client.ClickEvent;
import com.google.gwt.event.dom.client.ClickHandler;
import com.google.gwt.user.client.ui.Anchor;
import com.google.gwt.user.client.ui.Button;
import com.google.gwt.user.client.ui.FlowPanel;
import com.google.gwt.user.client.ui.TextArea;
import com.google.gwt.user.client.ui.TextBox;
import com.google.gwt.user.client.ui.Widget;

import com.threerings.gwt.ui.SmartTable;

import com.threerings.msoy.underwire.gwt.SupportEvent;
import com.threerings.msoy.underwire.gwt.SupportService;
import com.threerings.msoy.underwire.gwt.SupportServiceAsync;
import com.threerings.msoy.web.gwt.Pages;

import client.ui.MsoyUI;
import client.util.ClickCallback;
import client.util.InfoCallback;
import client.util.Link;

/**
 * Shows support staff the complaints, requests and notes that have been filed.
 */
public class InboxPanel extends FlowPanel
{
    public InboxPanel ()
    {
        setStyleName("supportInbox");
        load();
    }

    protected void load ()
    {
        _supportsvc.loadEvents(_openOnly, _offset, PER_PAGE + 1,
            new InfoCallback<List<SupportEvent>>() {
                public void onSuccess (List<SupportEvent> events) {
                    show(events);
                }
            });
    }

    protected void show (List<SupportEvent> events)
    {
        clear();

        Button newer = new Button(CSupport.msgs.inboxNewer(), new ClickHandler() {
            public void onClick (ClickEvent event) {
                _offset = Math.max(0, _offset - PER_PAGE);
                load();
            }
        });
        newer.setEnabled(_offset > 0);
        Button older = new Button(CSupport.msgs.inboxOlder(), new ClickHandler() {
            public void onClick (ClickEvent event) {
                _offset += PER_PAGE;
                load();
            }
        });
        older.setEnabled(events.size() > PER_PAGE);
        Button filter = new Button(
            _openOnly ? CSupport.msgs.inboxAll() : CSupport.msgs.inboxOpen(), new ClickHandler() {
                public void onClick (ClickEvent event) {
                    _openOnly = !_openOnly;
                    _offset = 0;
                    load();
                }
            });
        add(MsoyUI.createButtonRow(filter, newer, older));

        if (events.isEmpty()) {
            add(MsoyUI.createLabel(CSupport.msgs.inboxEmpty(), "infoLabel"));
        }
        for (int ii = 0, ll = Math.min(PER_PAGE, events.size()); ii < ll; ii++) {
            add(createEvent(events.get(ii)));
        }
    }

    protected Widget createEvent (final SupportEvent event)
    {
        final FlowPanel panel = MsoyUI.createFlowPanel("supportEvent");
        panel.add(MsoyUI.createLabel(event.subject, "supportSubject"));
        panel.add(MsoyUI.createLabel(
            CSupport.msgs.eventFrom("" + event.entered, event.sourceHandle), null));
        panel.add(createPerson(event.source, CSupport.msgs.eventAccount(event.source)));
        if (event.target != null) {
            panel.add(MsoyUI.createLabel(CSupport.msgs.eventAbout(), null));
            panel.add(createPerson(event.target, event.targetHandle));
        }
        if (event.chatHistory != null && event.chatHistory.length() > 0) {
            panel.add(MsoyUI.createLabel(event.chatHistory, "supportBody"));
        }
        // these come from what people reported, so don't let them be anything but plain links
        if (event.link != null && event.link.matches("^(https?://|/).*")) {
            panel.add(new Anchor(CSupport.msgs.eventLink(), event.link, "_blank"));
        }

        if (event.status != SupportEvent.OPEN) {
            panel.add(MsoyUI.createLabel(CSupport.msgs.eventResolved(), "tipLabel"));
            return panel;
        }
        final Button resolve = new Button(CSupport.msgs.eventResolve());
        panel.add(resolve);
        new ClickCallback<Void>(resolve) {
            @Override protected boolean callService () {
                _supportsvc.resolveEvent(event.eventId, this);
                return true;
            }
            @Override protected boolean gotResult (Void result) {
                resolve.setText(CSupport.msgs.eventResolved());
                return false; // leave the button disabled
            }
        };
        final int targetId = toMemberId(event.target);
        if (targetId != 0) {
            panel.add(createWarner(targetId, event.targetHandle));
        }
        return panel;
    }

    /**
     * Links to a member's account page if we have a member id, or just shows the supplied text.
     */
    protected Widget createPerson (String id, String name)
    {
        int memberId = toMemberId(id);
        return (memberId == 0) ? MsoyUI.createLabel(id, null) :
            Link.create(name, Pages.ADMINZ, "info", memberId);
    }

    protected Widget createWarner (final int memberId, String name)
    {
        SmartTable table = new SmartTable("supportWarn", 0, 5);
        table.setText(0, 0, CSupport.msgs.warnTitle(name), 2);
        table.setText(1, 0, CSupport.msgs.warnMessage());
        final TextArea warning = MsoyUI.createTextArea("", 40, 3);
        table.setWidget(1, 1, warning);
        table.setText(2, 0, CSupport.msgs.warnDays());
        final TextBox days = MsoyUI.createTextBox("0", 4, 4);
        table.setWidget(2, 1, days);
        Button send = new Button(CSupport.msgs.warnSend());
        table.setWidget(3, 1, send);
        new ClickCallback<Void>(send, CSupport.msgs.warnConfirm()) {
            @Override protected boolean callService () {
                if (warning.getText().trim().length() == 0) {
                    MsoyUI.errorNear(CSupport.msgs.errMissingMessage(), warning);
                    return false;
                }
                if (!days.getText().trim().matches("[0-9]{1,4}")) {
                    MsoyUI.errorNear(CSupport.msgs.errBadDays(), days);
                    return false;
                }
                _supportsvc.warnMember(memberId, warning.getText().trim(),
                                       Integer.parseInt(days.getText().trim()), this);
                return true;
            }
            @Override protected boolean gotResult (Void result) {
                MsoyUI.info(CSupport.msgs.warnSent());
                return true;
            }
        };
        return table;
    }

    protected static int toMemberId (String id)
    {
        return (id != null && id.matches("[0-9]{1,9}")) ? Integer.parseInt(id) : 0;
    }

    protected boolean _openOnly = true;
    protected int _offset;

    protected static final int PER_PAGE = 20;

    protected static final SupportServiceAsync _supportsvc = GWT.create(SupportService.class);
}
