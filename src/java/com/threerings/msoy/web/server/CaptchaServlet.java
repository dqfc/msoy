//
// $Id$

package com.threerings.msoy.web.server;

import java.io.IOException;

import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.google.inject.Inject;

import org.apache.commons.codec.binary.Base64;

import com.threerings.msoy.server.ServerConfig;

/**
 * Hands out captchas as JSON:
 * <pre>
 * GET /captcha
 * {"enabled": true, "id": "3k9v...", "image": "data:image/png;base64,..."}
 * {"enabled": false}
 * </pre>
 * Show the image, and send the id and what the user typed along with the request that needs it, for
 * example as RegisterInfo.captchaChallenge and RegisterInfo.captchaResponse. An id works only once
 * and for a limited time, see {@link CaptchaLogic}.
 */
public class CaptchaServlet extends HttpServlet
{
    @Override
    protected void doGet (HttpServletRequest req, HttpServletResponse rsp)
        throws IOException
    {
        rsp.setContentType("application/json");
        rsp.setHeader("Cache-Control", "no-store");
        if (!ServerConfig.captchaEnabled) {
            rsp.getWriter().print("{\"enabled\": false}");
            return;
        }
        CaptchaLogic.Captcha captcha = _captchaLogic.create();
        rsp.getWriter().print("{\"enabled\": true, \"id\": \"" + captcha.id + "\", " +
            "\"image\": \"data:image/png;base64," +
            new String(Base64.encodeBase64(captcha.image), "US-ASCII") + "\"}");
    }

    @Inject protected CaptchaLogic _captchaLogic;
}
