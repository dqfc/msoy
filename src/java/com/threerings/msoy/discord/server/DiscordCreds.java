//
// $Id$

package com.threerings.msoy.discord.server;

import com.threerings.msoy.web.gwt.ExternalCreds;
import com.threerings.msoy.web.gwt.ExternalSiteId;

/**
 * Identifies someone who logged on with Discord. Only {@link DiscordServlet} makes these, after
 * asking Discord who they are. Don't move this to a gwt package: then browsers could send us any
 * user id they like.
 */
public class DiscordCreds extends ExternalCreds
{
    /** Their Discord user id. */
    public final String userId;

    /** Their Discord user name, and the name they show to others, which may be null. */
    public final String username, globalName;

    /** Identifies their Discord picture, or null. */
    public final String avatar;

    public DiscordCreds (String userId, String username, String globalName, String avatar)
    {
        this.userId = userId;
        this.username = username;
        this.globalName = globalName;
        this.avatar = avatar;
    }

    @Override // from ExternalCreds
    public ExternalSiteId getSite ()
    {
        return ExternalSiteId.DISCORD;
    }

    @Override // from ExternalCreds
    public String getUserId ()
    {
        return userId;
    }

    @Override // from ExternalCreds
    public String getPlaceholderAddress ()
    {
        return userId + "@discord.com"; // see MemberMailUtil.PLACEHOLDER_PATTERNS
    }

    @Override // from ExternalCreds
    public String getSessionKey ()
    {
        return null;
    }

    @Override // from Object
    public String toString ()
    {
        return "discord:" + userId;
    }
}
