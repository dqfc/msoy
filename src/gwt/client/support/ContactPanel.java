//
// $Id$

package client.support;

import com.google.gwt.core.client.GWT;
import com.google.gwt.user.client.ui.Button;
import com.google.gwt.user.client.ui.TextArea;
import com.google.gwt.user.client.ui.TextBox;

import com.threerings.gwt.ui.SmartTable;

import com.threerings.msoy.underwire.gwt.SupportService;
import com.threerings.msoy.underwire.gwt.SupportServiceAsync;

import client.ui.MsoyUI;
import client.util.ClickCallback;

/**
 * Lets anyone, logged in or not, send a message to the support staff.
 */
public class ContactPanel extends SmartTable
{
    public ContactPanel ()
    {
        super("contactPanel", 0, 10);

        int row = 0;
        setText(row++, 0, CSupport.msgs.contactHelp(), 2);

        // we already know how to reach people who are logged in
        final TextBox email = CSupport.isGuest() ? MsoyUI.createTextBox("", 128, 40) : null;
        if (email != null) {
            setText(row, 0, CSupport.msgs.contactEmail());
            setWidget(row++, 1, email);
        }

        final TextBox subject =
            MsoyUI.createTextBox("", SupportService.MAX_SUBJECT_LENGTH, 40);
        setText(row, 0, CSupport.msgs.contactSubject());
        setWidget(row++, 1, subject);

        final TextArea message = MsoyUI.createTextArea("", 60, 12);
        setText(row, 0, CSupport.msgs.contactMessage());
        setWidget(row++, 1, message);

        Button send = new Button(CSupport.msgs.contactSend());
        setWidget(row++, 1, send);
        new ClickCallback<Void>(send) {
            @Override protected boolean callService () {
                String address = (email == null) ? null : email.getText().trim();
                if (address != null && !address.matches(MsoyUI.EMAIL_REGEX)) {
                    MsoyUI.errorNear(CSupport.msgs.errMissingEmail(), email);
                    return false;
                }
                if (subject.getText().trim().length() == 0) {
                    MsoyUI.errorNear(CSupport.msgs.errMissingSubject(), subject);
                    return false;
                }
                if (message.getText().trim().length() == 0) {
                    MsoyUI.errorNear(CSupport.msgs.errMissingMessage(), message);
                    return false;
                }
                _supportsvc.fileRequest(
                    address, subject.getText().trim(), message.getText().trim(), this);
                return true;
            }
            @Override protected boolean gotResult (Void result) {
                subject.setText("");
                message.setText("");
                MsoyUI.info(CSupport.msgs.contactSent());
                return true;
            }
        };
    }

    protected static final SupportServiceAsync _supportsvc = GWT.create(SupportService.class);
}
