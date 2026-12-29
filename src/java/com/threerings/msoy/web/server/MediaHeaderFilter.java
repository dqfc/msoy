//
// $Id$

package com.threerings.msoy.web.server;

import java.io.IOException;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletResponse;

/**
 * Adds headers to the media that people upload.
 */
public class MediaHeaderFilter implements Filter
{
    // from interface Filter
    public void init (FilterConfig config)
    {
        // nothing needed
    }

    // from interface Filter
    public void doFilter (ServletRequest req, ServletResponse rsp, FilterChain chain)
        throws IOException, ServletException
    {
        HttpServletResponse hrsp = (HttpServletResponse)rsp;
        // media may be configured to live on another host than the pages that show it, in which case
        // browsers want to hear that this is fine; it's all public and involves no cookies
        hrsp.setHeader("Access-Control-Allow-Origin", "*");
        // don't let browsers decide that an uploaded file is really a web page
        hrsp.setHeader("X-Content-Type-Options", "nosniff");
        chain.doFilter(req, rsp);
    }

    // from interface Filter
    public void destroy ()
    {
        // nothing needed
    }
}
