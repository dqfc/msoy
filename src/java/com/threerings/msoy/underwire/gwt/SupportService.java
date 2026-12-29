//
// $Id$

package com.threerings.msoy.underwire.gwt;

import java.util.List;

import com.google.gwt.user.client.rpc.RemoteService;
import com.google.gwt.user.client.rpc.RemoteServiceRelativePath;

import com.threerings.web.gwt.ServiceException;

/**
 * Lets people contact support, and lets support staff review what was sent in.
 */
@RemoteServiceRelativePath(SupportService.REL_PATH)
public interface SupportService extends RemoteService
{
    /** The entry point for this service. */
    public static final String ENTRY_POINT = "/undersvc";

    /** The relative path for this service. */
    public static final String REL_PATH = "../../.." + SupportService.ENTRY_POINT;

    /** The maximum length of a request's subject. */
    public static final int MAX_SUBJECT_LENGTH = 180;

    /** The maximum length of a request's message. */
    public static final int MAX_MESSAGE_LENGTH = 8192;

    /**
     * Files a support request. The email address is only used if the caller is not logged in.
     */
    void fileRequest (String email, String subject, String message)
        throws ServiceException;

    /**
     * Loads a page of events, newest first. Support only.
     */
    List<SupportEvent> loadEvents (boolean openOnly, int offset, int count)
        throws ServiceException;

    /**
     * Marks an event as resolved. Support only.
     */
    void resolveEvent (int eventId)
        throws ServiceException;

    /**
     * Shows a member a warning the next time they log in. If banDays is greater than zero they are
     * also logged off and kept out for that many days. Support only.
     */
    void warnMember (int memberId, String warning, int banDays)
        throws ServiceException;
}
