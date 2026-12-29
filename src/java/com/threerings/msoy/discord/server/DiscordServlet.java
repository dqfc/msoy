//
// $Id$

package com.threerings.msoy.discord.server;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.SecureRandom;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.google.inject.Inject;

import org.apache.commons.codec.binary.Base64;
import org.json.JSONException;
import org.json.JSONObject;

import com.samskivert.io.StreamUtil;
import com.samskivert.servlet.util.CookieUtil;

import com.threerings.web.gwt.ServiceException;

import com.threerings.msoy.admin.server.RuntimeConfig;
import com.threerings.msoy.data.all.VisitorInfo;
import com.threerings.msoy.server.MsoyAuthenticator;
import com.threerings.msoy.server.ServerConfig;
import com.threerings.msoy.server.persist.MemberRecord;
import com.threerings.msoy.server.persist.MemberRepository;
import com.threerings.msoy.web.gwt.WebCreds;
import com.threerings.msoy.web.gwt.WebUserService;
import com.threerings.msoy.web.server.AffiliateCookie;
import com.threerings.msoy.web.server.MemberHelper;
import com.threerings.msoy.web.server.VisitorCookie;

import static com.threerings.msoy.Log.log;

/**
 * Lets people log on with their Discord account, using OAuth2:
 * <ul>
 * <li> /discord/status.js tells our pages whether to show the Discord button </li>
 * <li> /discord/logon sends the browser to Discord, which asks the user if this is OK. With
 *      ?link=t it connects Discord to the account they're logged on with. </li>
 * <li> /discord/callback is where Discord sends them back to. We ask Discord who they are, and log
 *      them on. If they're new here, they get an account. </li>
 * </ul>
 */
public class DiscordServlet extends HttpServlet
{
    /** Thrown with a message for the user if something isn't right. */
    protected static class DiscordException extends Exception
    {
        public DiscordException (String message)
        {
            super(message);
        }
    }

    @Override // from HttpServlet
    protected void doGet (HttpServletRequest req, HttpServletResponse rsp)
        throws IOException
    {
        boolean enabled = !ServerConfig.discordId.equals("");
        String path = String.valueOf(req.getPathInfo());
        rsp.setHeader("Cache-Control", "no-store");
        if (path.equals("/status.js")) {
            rsp.setContentType("text/javascript");
            rsp.getWriter().println("window.WHIRLED_DISCORD = " + enabled + ";");

        } else if (enabled && path.equals("/logon")) {
            // Discord hands this back to us, so that we know that this browser started it
            String state = new BigInteger(130, _random).toString(32);
            setStateCookie(rsp, state + ("t".equals(req.getParameter("link")) ? LINK : ""), 600);
            rsp.sendRedirect(ServerConfig.discordURL + "/oauth2/authorize?" + encode(
                "response_type", "code", "client_id", ServerConfig.discordId,
                "scope", "identify", "state", state, "redirect_uri", getCallbackURL()));

        } else if (enabled && path.equals("/callback")) {
            try {
                rsp.sendRedirect(handleCallback(req, rsp));
            } catch (DiscordException de) {
                rsp.setContentType("text/html; charset=UTF-8");
                rsp.getWriter().println("<!DOCTYPE html><title>Discord</title>" +
                    "<body style=\"background: #89C6E3; color: #0A3A54; font: 18px sans-serif; " +
                    "text-align: center; padding-top: 80px\"><p>" + de.getMessage() +
                    "</p><p><a href=\"/#account-logon\">Go back</a></p></body>");
            }

        } else {
            rsp.sendError(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    /**
     * Logs the user on, and returns the page to send them to.
     */
    protected String handleCallback (HttpServletRequest req, HttpServletResponse rsp)
        throws IOException, DiscordException
    {
        String expected = CookieUtil.getCookieValue(req, STATE_COOKIE);
        setStateCookie(rsp, "", 0);
        boolean link = expected != null && expected.endsWith(LINK);
        if (link) {
            expected = expected.substring(0, expected.length() - LINK.length());
        }
        String state = req.getParameter("state");
        if (expected == null || expected.length() == 0 || !expected.equals(state)) {
            throw new DiscordException("That didn't work. Please try again, starting from " +
                ServerConfig.getServerURL());
        }
        String code = req.getParameter("code");
        if (code == null) {
            return link ? "/#account-edit" : "/#account-logon"; // they changed their mind
        }

        DiscordCreds creds = askDiscord(code);
        if (link) {
            link(req, creds);
            return "/#account-edit";
        }
        logon(req, rsp, creds);
        return "/";
    }

    protected void logon (HttpServletRequest req, HttpServletResponse rsp, DiscordCreds creds)
        throws DiscordException
    {
        if (!_runtime.server.registrationEnabled &&
                _memberRepo.lookupAnyExternalAccount(creds.getSite(), creds.userId) == null) {
            throw new DiscordException("We are not currently allowing new registrations.");
        }
        VisitorInfo visitor = VisitorCookie.get(req);
        MemberRecord mrec;
        try {
            mrec = _author.authenticateSession(creds,
                (visitor == null) ? new VisitorInfo() : visitor, AffiliateCookie.fromWeb(req), 0);
        } catch (ServiceException se) {
            log.info("Discord logon refused", "creds", creds, "why", se.getMessage());
            throw new DiscordException("Sorry, you can't log on with this account right now.");
        }
        String token = _memberRepo.startOrJoinSession(mrec.memberId, WebUserService.SESSION_DAYS);
        _mhelper.mapMemberId(token, mrec.memberId);
        AffiliateCookie.clear(rsp);
        // our pages read this too, and make it in the same way when someone logs on there
        Cookie cookie = new Cookie(WebCreds.credsCookie(), token);
        cookie.setMaxAge(WebUserService.SESSION_DAYS * 24*60*60);
        cookie.setPath("/");
        rsp.addCookie(cookie);
    }

    protected void link (HttpServletRequest req, DiscordCreds creds)
        throws DiscordException
    {
        MemberRecord mrec = _mhelper.getAuthedUser(
            CookieUtil.getCookieValue(req, WebCreds.credsCookie()));
        if (mrec == null || mrec.isPermaguest()) {
            throw new DiscordException("Please log on first.");
        }
        int memberId = _memberRepo.lookupExternalAccount(creds.getSite(), creds.userId);
        if (memberId == mrec.memberId) {
            return;
        } else if (memberId != 0) {
            throw new DiscordException(
                "That Discord account is already connected to somebody else here.");
        } else if (_memberRepo.loadExternalMappings(mrec.memberId).containsKey(creds.getSite())) {
            throw new DiscordException("You are already connected to another Discord account.");
        }
        _memberRepo.mapExternalAccount(creds.getSite(), creds.userId, mrec.memberId);
        log.info("Connected Discord account", "who", mrec.who(), "creds", creds);
    }

    /**
     * Trades the code that Discord gave to the browser for information about the user.
     */
    protected DiscordCreds askDiscord (String code)
        throws DiscordException
    {
        try {
            String token = fetch("/api/oauth2/token",
                "Basic " + base64(ServerConfig.discordId + ":" + ServerConfig.discordSecret),
                encode("grant_type", "authorization_code", "code", code,
                       "redirect_uri", getCallbackURL())).getString("access_token");
            JSONObject user = fetch("/api/users/@me", "Bearer " + token, null);
            String userId = user.getString("id");
            if (!userId.matches("[0-9]{1,20}")) {
                throw new IOException("Strange user id from Discord: " + userId);
            }
            String avatar = user.isNull("avatar") ? null : user.getString("avatar");
            return new DiscordCreds(userId, user.getString("username"),
                user.isNull("global_name") ? null : user.getString("global_name"),
                (avatar != null && avatar.matches("[0-9a-z_]+")) ? avatar : null);

        } catch (IOException ioe) {
            log.warning("Failed to log on with Discord", ioe);
        } catch (JSONException je) {
            log.warning("Failed to understand Discord", je);
        }
        throw new DiscordException("Discord isn't answering properly. Please try again later.");
    }

    /**
     * Asks Discord something. This is a POST request if there's a body.
     */
    protected JSONObject fetch (String path, String authorization, String body)
        throws IOException, JSONException
    {
        HttpURLConnection conn =
            (HttpURLConnection)new URL(ServerConfig.discordURL + path).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Authorization", authorization);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", "Whirled");
        if (body != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            conn.getOutputStream().write(body.getBytes("UTF-8"));
        }
        int status = conn.getResponseCode();
        InputStream in = (status == 200) ? conn.getInputStream() : conn.getErrorStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (in != null) {
            try {
                byte[] buffer = new byte[4096];
                for (int count; out.size() < 100000 && (count = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, count);
                }
            } finally {
                StreamUtil.close(in);
            }
        }
        String response = out.toString("UTF-8");
        if (status != 200) {
            // for example "invalid_client" if the id or secret in our settings is wrong
            throw new IOException("Discord says " + status + " to " + path + ": " +
                response.substring(0, Math.min(200, response.length())));
        }
        return new JSONObject(response);
    }

    protected static void setStateCookie (HttpServletResponse rsp, String value, int seconds)
    {
        // this version of the servlet library can't make all of this
        rsp.addHeader("Set-Cookie", STATE_COOKIE + "=" + value + "; Path=/discord; Max-Age=" +
            seconds + "; HttpOnly; SameSite=Lax" +
            (ServerConfig.getServerURL().startsWith("https:") ? "; Secure" : ""));
    }

    protected static String getCallbackURL ()
    {
        return ServerConfig.getServerURL() + "discord/callback";
    }

    protected static String base64 (String text)
        throws IOException
    {
        return new String(Base64.encodeBase64(text.getBytes("UTF-8")), "US-ASCII");
    }

    protected static String encode (String... params)
        throws IOException
    {
        StringBuilder query = new StringBuilder();
        for (int ii = 0; ii < params.length; ii += 2) {
            query.append(ii == 0 ? "" : "&").append(params[ii]).append("=")
                .append(URLEncoder.encode(params[ii + 1], "UTF-8"));
        }
        return query.toString();
    }

    protected final SecureRandom _random = new SecureRandom();

    @Inject protected MemberHelper _mhelper;
    @Inject protected MemberRepository _memberRepo;
    @Inject protected MsoyAuthenticator _author;
    @Inject protected RuntimeConfig _runtime;

    protected static final String STATE_COOKIE = "discord";
    protected static final String LINK = ".link";
}
