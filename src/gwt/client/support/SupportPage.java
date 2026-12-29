//
// $Id$

package client.support;

import com.google.gwt.core.client.GWT;

import com.threerings.msoy.web.gwt.Args;
import com.threerings.msoy.web.gwt.Pages;

import client.shell.Page;
import client.ui.MsoyUI;

/**
 * Displays the contact form, and the inbox where support staff read what was sent.
 */
public class SupportPage extends Page
{
    @Override // from Page
    public void onHistoryChanged (Args args)
    {
        if (!args.get(0, "").equals("admin")) {
            setContent(CSupport.msgs.contactTitle(), new ContactPanel());
        } else if (CSupport.isSupport()) {
            setContent(CSupport.msgs.supportTitle(), new InboxPanel());
        } else {
            setContent(CSupport.msgs.supportTitle(),
                       MsoyUI.createLabel(CSupport.msgs.lackPrivileges(), "infoLabel"));
        }
    }

    @Override
    public Pages getPageId ()
    {
        return Pages.SUPPORT;
    }

    @Override // from Page
    protected void initContext ()
    {
        super.initContext();
        CSupport.msgs = (SupportMessages)GWT.create(SupportMessages.class);
    }
}
