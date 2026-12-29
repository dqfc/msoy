//
// $Id$

package com.threerings.msoy.underwire.gwt;

import java.util.Date;

import com.google.gwt.user.client.rpc.IsSerializable;

/**
 * A complaint, support request or note, as shown to support staff.
 */
public class SupportEvent
    implements IsSerializable
{
    /** Status: needs attention from support. */
    public static final int OPEN = 0;

    /** Status: has been dealt with. */
    public static final int RESOLVED_CLOSED = 1;

    /** The maximum length of an event's body, enforced when it is stored. */
    public static final int MAX_BODY_LENGTH = 65535;

    /** The unique id of this event. */
    public int eventId;

    /** When this event was filed. */
    public Date entered;

    /** One of {@link #OPEN} or {@link #RESOLVED_CLOSED}. */
    public int status;

    /** The member id (or email address, for guests) of the person who filed this event. */
    public String source;

    /** The display name of the person who filed this event. */
    public String sourceHandle;

    /** The member id of the person about whom this event was filed, or null. */
    public String target;

    /** The display name of the person about whom this event was filed, or null. */
    public String targetHandle;

    /** A one line summary. */
    public String subject;

    /** The body of the request, or the chat history that accompanied a complaint. */
    public String chatHistory;

    /** A link to the thing being reported, or null. */
    public String link;
}
