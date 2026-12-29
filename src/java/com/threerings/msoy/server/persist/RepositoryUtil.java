//
// $Id$

package com.threerings.msoy.server.persist;

import java.sql.Timestamp;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.postgresql.ds.PGPoolingDataSource;

import com.samskivert.util.Calendars;
import com.samskivert.util.Config;
import com.samskivert.util.StringUtil;

import com.samskivert.jdbc.ConnectionProvider;
import com.samskivert.jdbc.DataSourceConnectionProvider;
import com.samskivert.jdbc.StaticConnectionProvider;

/**
 * Repository related utility methods.
 */
public class RepositoryUtil
{
    /**
     * Returns a timestamp that cuts off the specified number of days in the past at midnight
     * rather than at the current time minus that many milliseconds. Use this when using cutoffs
     * for timestamps in queries to ensure that they can be cached.
     */
    public static Timestamp getCutoff (int days)
    {
        return Calendars.now().zeroTime().addDays(-days).toTimestamp();
    }

    public static ConnectionProvider createConnectionProvider (Config config)
        throws Exception
    {
        // if we are dealing with an old-school configuration, just use the no-connection-pool bits
        String url = config.getValue("db.default.url", "");
        if (!StringUtil.isBlank(url)) {
            return new StaticConnectionProvider(config.getSubProperties("db"));
        }
        // otherwise do things using a postgres pooled data source
        return new DataSourceConnectionProvider(
            "jdbc:postgresql", createPool(config, "readonly"), createPool(config, "readwrite"));
    }

    /**
     * Creates a connection pool. Settings are read from <code>db.TYPE.*</code>, and any that are
     * missing there are read from <code>db.default.*</code>.
     */
    protected static DataSource createPool (Config config, String type)
    {
        PGPoolingDataSource source = new PGPoolingDataSource();
        // pool names must be unique in the JVM, and we may be asked to create more than one pool
        source.setDataSourceName("msoy-" + type + "-" + _poolCount.incrementAndGet());
        source.setServerName(getValue(config, type, "server", "localhost"));
        source.setPortNumber(Integer.parseInt(getValue(config, type, "port", "5432")));
        source.setDatabaseName(getValue(config, type, "database", "msoy"));
        source.setUser(getValue(config, type, "username", ""));
        source.setPassword(getValue(config, type, "password", ""));
        source.setInitialConnections(1);
        source.setMaxConnections(Integer.parseInt(getValue(config, type, "maxconns", "5")));
        return source;
    }

    protected static String getValue (Config config, String type, String key, String defval)
    {
        String value = config.getValue("db." + type + "." + key, "");
        return !StringUtil.isBlank(value) ? value : config.getValue("db.default." + key, defval);
    }

    /** Used to give each connection pool a unique name. */
    protected static final AtomicInteger _poolCount = new AtomicInteger();
}
