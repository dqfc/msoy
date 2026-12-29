//
// $Id$

package client.shell;

import com.google.gwt.event.dom.client.ClickEvent;
import com.google.gwt.event.dom.client.ClickHandler;
import com.google.gwt.user.client.ui.Image;

import client.ui.MsoyUI;

/**
 * Lets people log on with Discord. Everything else happens in DiscordServlet.
 */
public class DiscordConnect
{
    /**
     * Returns whether this server is set up to work with Discord. See index.html.
     */
    public static native boolean isAvailable () /*-{
        return $wnd.top.WHIRLED_DISCORD === true;
    }-*/;

    /**
     * Creates the "Connect with Discord" button.
     *
     * @param link if true, it connects the account that the user is logged on with to Discord,
     * otherwise it logs them on.
     */
    public static Image createButton (final boolean link)
    {
        Image button = MsoyUI.createActionImage(
            "/images/account/dcconnect.png", "Connect with Discord", new ClickHandler() {
            public void onClick (ClickEvent event) {
                open("/discord/logon" + (link ? "?link=t" : ""));
            }
        });
        button.getElement().setAttribute("alt", "Connect with Discord");
        return button;
    }

    protected static native void open (String url) /*-{
        $wnd.top.location.href = url;
    }-*/;
}
