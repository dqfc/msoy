//
// $Id$

package com.threerings.msoy.facebook.tests;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.apache.commons.codec.binary.Base64;

import org.junit.Test;
import static org.junit.Assert.*;

import com.threerings.msoy.facebook.server.FacebookAuthHandler;

/**
 * Tests that we only believe what Facebook signed.
 */
public class FacebookAuthHandlerUnitTest
{
    @Test
    public void testSignedRequest ()
        throws Exception
    {
        String good = sign("{\"algorithm\":\"HMAC-SHA256\",\"user_id\":\"1234\"}", "secret");
        String other = sign("{\"algorithm\":\"HMAC-SHA256\",\"user_id\":\"99\"}", "guess");
        assertEquals("1234", FacebookAuthHandler.getSignedUserId(good, "secret"));
        assertNull(FacebookAuthHandler.getSignedUserId(good, "another"));
        assertNull(FacebookAuthHandler.getSignedUserId(other, "secret"));
        assertNull(FacebookAuthHandler.getSignedUserId(
            good.substring(0, good.indexOf('.')) + other.substring(other.indexOf('.')), "secret"));
        assertNull(FacebookAuthHandler.getSignedUserId(sign("{}", "secret"), "secret"));
    }

    @Test
    public void testNothing ()
        throws Exception
    {
        String good = sign("{\"user_id\":\"1234\"}", "secret");
        assertNull(FacebookAuthHandler.getSignedUserId(good, null));
        assertNull(FacebookAuthHandler.getSignedUserId(good, ""));
        assertNull(FacebookAuthHandler.getSignedUserId(null, "secret"));
        assertNull(FacebookAuthHandler.getSignedUserId("", "secret"));
        assertNull(FacebookAuthHandler.getSignedUserId(".", "secret"));
        assertNull(FacebookAuthHandler.getSignedUserId("e30", "secret"));
    }

    protected static String sign (String payload, String secret)
        throws Exception
    {
        String data = encode(payload.getBytes("UTF-8"));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes("UTF-8"), "HmacSHA256"));
        return encode(mac.doFinal(data.getBytes("UTF-8"))) + "." + data;
    }

    protected static String encode (byte[] data)
        throws Exception
    {
        return new String(Base64.encodeBase64(data), "US-ASCII")
            .replace('+', '-').replace('/', '_').replace("=", "");
    }
}
