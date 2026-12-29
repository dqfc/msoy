//
// $Id$

package com.threerings.msoy.discord.server;

import java.io.IOException;

import com.google.inject.Inject;
import com.google.inject.Singleton;

import com.threerings.web.gwt.ServiceException;

import com.threerings.msoy.data.all.MemberName;
import com.threerings.msoy.server.ExternalAuthHandler;
import com.threerings.msoy.server.MemberLogic;
import com.threerings.msoy.server.ServerConfig;
import com.threerings.msoy.web.gwt.ExternalCreds;
import com.threerings.msoy.web.gwt.ServiceCodes;
import com.threerings.msoy.web.server.RemoteUploadFile;
import com.threerings.msoy.web.server.UploadUtil;

import static com.threerings.msoy.Log.log;

/**
 * Makes accounts for people who log on with Discord.
 */
@Singleton
public class DiscordAuthHandler extends ExternalAuthHandler
{
    @Override // from ExternalAuthHandler
    public void validateCredentials (ExternalCreds creds)
        throws ServiceException
    {
        // Discord told us who this is, unless it's something other than what our servlet made
        if (!(creds instanceof DiscordCreds)) {
            log.warning("Refusing made up Discord credentials", "creds", creds);
            throw new ServiceException(ServiceCodes.E_ACCESS_DENIED);
        }
    }

    @Override // from ExternalAuthHandler
    public Info getInfo (ExternalCreds creds)
        throws ServiceException
    {
        DiscordCreds discord = (DiscordCreds)creds;
        Info info = new Info();
        info.displayName = pickName(
            discord.globalName, discord.username, "Discord " + discord.username);
        info.profile.realName = "";
        info.profile.location = "";
        if (discord.avatar != null) {
            try {
                info.profile.setPhoto(UploadUtil.publishThumbnail(new RemoteUploadFile(
                    ServerConfig.discordMediaURL + "/avatars/" + discord.userId + "/" +
                    discord.avatar + ".png?size=128")).getMediaDesc());
            } catch (IOException ioe) {
                log.warning("Failed to copy picture from Discord", "creds", creds, ioe);
            } catch (RuntimeException re) {
                log.warning("Failed to copy picture from Discord", "creds", creds, re);
            }
        }
        return info;
    }

    /**
     * Returns the first of these names that is fine to use here. People can change it later.
     */
    protected String pickName (String... names)
    {
        for (String name : names) {
            if (name == null) {
                continue;
            }
            // our fonts don't have emoji and other fancy characters
            name = name.replaceAll("[^\\p{L}\\p{M}\\p{N}\\p{P} ]|[\\x{10000}-\\x{10FFFF}]", "")
                .replaceAll(" +", " ").trim();
            if (name.length() > MemberName.MAX_DISPLAY_NAME_LENGTH) {
                name = name.substring(0, MemberName.MAX_DISPLAY_NAME_LENGTH).trim();
            }
            try {
                _memberLogic.validateDisplayName(name, false);
                return name;
            } catch (ServiceException se) {
                // try the next one
            }
        }
        return "Discord Friend";
    }

    @Inject protected MemberLogic _memberLogic;
}
