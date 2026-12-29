//
// $Id$

package com.threerings.msoy.facebook.server;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.sql.Date;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.apache.commons.codec.binary.Base64;
import org.json.JSONException;
import org.json.JSONObject;

import com.restfb.DefaultFacebookClient;
import com.restfb.types.User;

import com.google.common.collect.Lists;
import com.google.inject.Inject;
import com.google.inject.Singleton;

import com.samskivert.util.StringUtil;

import com.threerings.orth.data.MediaDescSize;

import com.threerings.web.gwt.ServiceException;

import com.threerings.msoy.facebook.server.persist.FacebookRepository;
import com.threerings.msoy.profile.gwt.Profile;
import com.threerings.msoy.server.ExternalAuthHandler;
import com.threerings.msoy.web.gwt.ExternalCreds;
import com.threerings.msoy.web.gwt.FacebookCreds;
import com.threerings.msoy.web.gwt.ServiceCodes;
import com.threerings.msoy.web.server.RemoteUploadFile;
import com.threerings.msoy.web.server.UploadUtil;
import com.threerings.msoy.web.server.UploadUtil.PublishingResult;

import static com.threerings.msoy.Log.log;

/**
 * Handles Facebook authentication.
 */
@Singleton
public class FacebookAuthHandler extends ExternalAuthHandler
{
    // trophy bundle: 48939637184

    public static ExternalAuthHandler getInstance ()
    {
        return new FacebookAuthHandler();
    }

    @Override // from ExternalAuthHandler
    public void validateCredentials (ExternalCreds creds)
        throws ServiceException
    {
        Integer appId = creds.getSite().getFacebookAppId();
        if (creds instanceof FacebookCreds) {
            // the browser gets this from Facebook, signed with the secret that only we also know
            if (appId == null) { // our pages don't know which app they're using
                appId = _faceLogic.getDefaultGamesSite().getFacebookAppId();
            }
            String secret = (appId == null) ? null : _faceRepo.loadAppFacebookInfo(appId).appSecret;
            String userId = getSignedUserId(((FacebookCreds)creds).signedRequest, secret);
            if (userId != null && userId.equals(creds.getUserId())) {
                return;
            }
        } else if (creds instanceof FacebookAppCreds) {
            // FacebookCallbackServlet checked the signature, and browsers can't know the secret
            Integer gameId = creds.getSite().getFacebookGameId();
            String secret = (appId != null) ? _faceRepo.loadAppFacebookInfo(appId).appSecret :
                (gameId != null) ? _faceRepo.loadGameFacebookInfo(gameId).appSecret : null;
            if (!StringUtil.isBlank(secret) &&
                    secret.equals(((FacebookAppCreds)creds).appSecret)) {
                return;
            }
        }
        log.warning("Refusing Facebook credentials", "site", creds.getSite(),
            "userId", creds.getUserId());
        throw new ServiceException(ServiceCodes.E_ACCESS_DENIED);
    }

    /**
     * Returns the id of the user that this signed request from Facebook is about, or null if it
     * wasn't signed with our secret.
     */
    public static String getSignedUserId (String signedRequest, String secret)
    {
        int dot = (signedRequest == null) ? -1 : signedRequest.indexOf('.');
        if (dot == -1 || StringUtil.isBlank(secret)) {
            return null;
        }
        try {
            String payload = signedRequest.substring(dot + 1);
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes("UTF-8"), "HmacSHA256"));
            if (!MessageDigest.isEqual(mac.doFinal(payload.getBytes("UTF-8")),
                                       decode(signedRequest.substring(0, dot)))) {
                return null;
            }
            return new JSONObject(new String(decode(payload), "UTF-8")).getString("user_id");
        } catch (GeneralSecurityException gse) {
            throw new RuntimeException(gse);
        } catch (UnsupportedEncodingException uee) {
            throw new RuntimeException(uee);
        } catch (JSONException je) {
            return null;
        }
    }

    protected static byte[] decode (String base64url)
        throws UnsupportedEncodingException
    {
        return Base64.decodeBase64(
            base64url.replace('-', '+').replace('_', '/').getBytes("US-ASCII"));
    }

    @Override // from ExternalAuthHandler
    public Info getInfo (ExternalCreds creds)
        throws ServiceException
    {
        DefaultFacebookClient client;
        if (creds instanceof FacebookCreds) {
            client = new DefaultFacebookClient(((FacebookCreds)creds).accessToken);
        } else if (creds instanceof FacebookAppCreds) {
            throw new IllegalArgumentException("Canvas apps are unimplemented!");
        } else {
            throw new IllegalArgumentException("Invalid creds: " + creds);
        }

        Info info = new Info();
        try {
            // Lookup information from this user's Facebook profile
            User user = client.fetchObject("me", User.class);
            info.displayName = user.getFirstName();
            if ("male".equalsIgnoreCase(user.getGender())) {
                info.profile.sex = Profile.SEX_MALE;
            } else if ("female".equalsIgnoreCase(user.getGender())) {
                info.profile.sex = Profile.SEX_FEMALE;
            }
            info.profile.realName = user.getName();
            info.profile.location = (user.getLocation() != null) ?
                user.getLocation().getName() : "";

            java.util.Date bday = user.getBirthdayAsDate();
            info.profile.birthday = bday != null ? new Date(bday.getTime()) : null;
            info.friendIds = _faceLogic.fetchFriends(client);

            try {
                PublishingResult result = UploadUtil.publishThumbnail(new RemoteUploadFile(
                    "http://graph.facebook.com/" + user.getId() + "/picture"));
                log.info("Got photo", "media", result.getMediaDesc());
                info.profile.setPhoto(result.getMediaDesc());
            } catch (IOException e) {
                log.warning("Failed to copy profile photo from Facebook", e);
            }

            return info;

        } catch (Exception e) {
            log.warning("Facebook getInfo() failed", "creds", creds, e);
            throw new ServiceException(ServiceCodes.E_INTERNAL_ERROR);
        }
    }

    @Inject protected FacebookLogic _faceLogic;
    @Inject protected FacebookRepository _faceRepo;
}
