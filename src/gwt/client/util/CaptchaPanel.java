//
// $Id$

package client.util;

import com.google.gwt.core.client.GWT;
import com.google.gwt.core.client.JavaScriptObject;
import com.google.gwt.event.dom.client.ClickEvent;
import com.google.gwt.event.dom.client.ClickHandler;
import com.google.gwt.http.client.Request;
import com.google.gwt.http.client.RequestBuilder;
import com.google.gwt.http.client.RequestCallback;
import com.google.gwt.http.client.RequestException;
import com.google.gwt.http.client.Response;
import com.google.gwt.user.client.ui.FlowPanel;
import com.google.gwt.user.client.ui.Image;
import com.google.gwt.user.client.ui.TextBox;
import com.google.gwt.user.client.ui.Widget;

import client.shell.ShellMessages;
import client.ui.MsoyUI;

/**
 * Asks the user to type the distorted letters in a picture that the server makes. Stays empty if
 * the server has captchas turned off. The server must check the result, see its CaptchaLogic.
 */
public class CaptchaPanel extends FlowPanel
{
    public CaptchaPanel ()
    {
        addStyleName("Captcha");
        reload();
    }

    /**
     * Gets a new picture. This is needed after each try, whether the answer was right or not.
     */
    public void reload ()
    {
        _id = null;
        RequestBuilder request = new RequestBuilder(RequestBuilder.GET, "/captcha");
        request.setCallback(new RequestCallback() {
            public void onResponseReceived (Request request, Response response) {
                if (response.getStatusCode() == Response.SC_OK) {
                    gotCaptcha(parse(response.getText()));
                } else {
                    failed();
                }
            }
            public void onError (Request request, Throwable cause) {
                failed();
            }
        });
        try {
            request.send();
        } catch (RequestException re) {
            failed();
        }
    }

    /** Returns the id of the captcha, or null if there is none. */
    public String getId ()
    {
        return _id;
    }

    /** Returns what the user typed. */
    public String getAnswer ()
    {
        return _answer.getText().trim();
    }

    /** Returns whether we're waiting for the user to type something. */
    public boolean needsAnswer ()
    {
        return _id != null && getAnswer().length() == 0;
    }

    /** Puts the cursor in the text box. */
    public void focus ()
    {
        _answer.setFocus(true);
    }

    protected void gotCaptcha (Captcha captcha)
    {
        clear();
        if (!captcha.isEnabled()) {
            return;
        }
        _id = captcha.getId();
        add(MsoyUI.createLabel(_cmsgs.captchaTitle(), null));
        Image picture = new Image(captcha.getImage());
        picture.setAltText(_cmsgs.captchaAlt());
        add(picture);
        _answer.setText("");
        _answer.getElement().setAttribute("autocomplete", "off");
        _answer.getElement().setAttribute("autocapitalize", "characters");
        _answer.getElement().setAttribute("spellcheck", "false");
        _answer.getElement().setAttribute("aria-label", _cmsgs.captchaTitle());
        add(_answer);
        add(retryLink(_cmsgs.captchaAnother()));
    }

    protected void failed ()
    {
        clear();
        add(MsoyUI.createLabel(_cmsgs.captchaFailed(), null));
        add(retryLink(_cmsgs.captchaRetry()));
    }

    protected Widget retryLink (String text)
    {
        return MsoyUI.createActionLabel(text, new ClickHandler() {
            public void onClick (ClickEvent event) {
                reload();
            }
        });
    }

    protected static native Captcha parse (String json) /*-{
        return $wnd.JSON.parse(json);
    }-*/;

    /** What the server sends us. */
    protected static class Captcha extends JavaScriptObject
    {
        protected Captcha () {}
        public final native boolean isEnabled () /*-{ return this.enabled; }-*/;
        public final native String getId () /*-{ return this.id; }-*/;
        public final native String getImage () /*-{ return this.image; }-*/;
    }

    protected String _id;
    protected TextBox _answer = new TextBox();

    protected static final ShellMessages _cmsgs = GWT.create(ShellMessages.class);
}
