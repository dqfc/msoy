//
// $Id$

package com.threerings.msoy.underwire.gwt;

import java.util.List;

import com.google.gwt.user.client.rpc.AsyncCallback;

/**
 * Provides the asynchronous version of {@link SupportService}.
 */
public interface SupportServiceAsync
{
    /**
     * The async version of {@link SupportService#fileRequest}.
     */
    void fileRequest (String email, String subject, String message, AsyncCallback<Void> callback);

    /**
     * The async version of {@link SupportService#loadEvents}.
     */
    void loadEvents (boolean openOnly, int offset, int count,
                     AsyncCallback<List<SupportEvent>> callback);

    /**
     * The async version of {@link SupportService#resolveEvent}.
     */
    void resolveEvent (int eventId, AsyncCallback<Void> callback);

    /**
     * The async version of {@link SupportService#warnMember}.
     */
    void warnMember (int memberId, String warning, int banDays, AsyncCallback<Void> callback);
}
