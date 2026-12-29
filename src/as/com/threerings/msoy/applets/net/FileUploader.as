//
// $Id$

package com.threerings.msoy.applets.net {

import flash.events.DataEvent;
import flash.events.Event;
import flash.events.EventDispatcher;
import flash.events.IOErrorEvent;
import flash.events.SecurityErrorEvent;
import flash.net.FileReference;
import flash.net.URLLoader;

/**
 * Dispatched when the file was sent, with the response from the server.
 * @eventType flash.events.DataEvent.UPLOAD_COMPLETE_DATA
 */
[Event(name="uploadCompleteData", type="flash.events.DataEvent")]

/**
 * @eventType flash.events.IOErrorEvent.IO_ERROR
 */
[Event(name="ioError", type="flash.events.IOErrorEvent")]

/**
 * @eventType flash.events.SecurityErrorEvent.SECURITY_ERROR
 */
[Event(name="securityError", type="flash.events.SecurityErrorEvent")]

/**
 * Sends a file that the user chose to the server. Ruffle doesn't have FileReference.upload(), so
 * this reads the file and then posts what's in it.
 */
public class FileUploader extends EventDispatcher
{
    public function upload (
        file :FileReference, servlet :String, authToken :String, mediaIds :String) :void
    {
        _file = file;
        _servlet = servlet;
        _authToken = authToken;
        _mediaIds = mediaIds;

        _file.addEventListener(Event.COMPLETE, handleFileRead);
        _file.addEventListener(IOErrorEvent.IO_ERROR, dispatchEvent);
        _file.load();
    }

    public function cancel () :void
    {
        if (_file != null) {
            _file.removeEventListener(Event.COMPLETE, handleFileRead);
            _file.removeEventListener(IOErrorEvent.IO_ERROR, dispatchEvent);
        }
        if (_loader != null) {
            _loader.removeEventListener(Event.COMPLETE, handleSent);
            _loader.removeEventListener(IOErrorEvent.IO_ERROR, dispatchEvent);
            _loader.removeEventListener(SecurityErrorEvent.SECURITY_ERROR, dispatchEvent);
            try {
                _loader.close();
            } catch (err :Error) {
                // it wasn't busy
            }
            _loader = null;
        }
    }

    protected function handleFileRead (event :Event) :void
    {
        _file.removeEventListener(Event.COMPLETE, handleFileRead);

        _loader = new URLLoader();
        _loader.addEventListener(Event.COMPLETE, handleSent);
        _loader.addEventListener(IOErrorEvent.IO_ERROR, dispatchEvent);
        _loader.addEventListener(SecurityErrorEvent.SECURITY_ERROR, dispatchEvent);
        _loader.load(MediaUploadUtil.createRequest(
            _servlet, _authToken, _mediaIds, _file.name, _file.data));
    }

    protected function handleSent (event :Event) :void
    {
        dispatchEvent(new DataEvent(
            DataEvent.UPLOAD_COMPLETE_DATA, false, false, String(_loader.data)));
    }

    protected var _file :FileReference;
    protected var _servlet :String;
    protected var _authToken :String;
    protected var _mediaIds :String;
    protected var _loader :URLLoader;
}
}
