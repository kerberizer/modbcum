package net.idea.modbcum.c;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

import net.idea.modbcum.i.exceptions.AmbitException;

public class MySQLSingleConnection<CONTEXT> extends
		DBConnectionConfigurable<CONTEXT> {

	public MySQLSingleConnection(CONTEXT context, String configFile) {
		super(context, configFile);
	}
	public MySQLSingleConnection(CONTEXT context, File configFile) {
		super(context, configFile);
	}
	public synchronized Connection getConnection(String connectionURI)
			throws AmbitException, SQLException {
		// the driver registers itself once on class load; registering a new
		// instance per call accumulates them forever in DriverManager
		try {
			Class.forName("com.mysql.jdbc.Driver");
		} catch (ClassNotFoundException x) {
			throw new AmbitException(x);
		}
		return DriverManager.getConnection(connectionURI);
	}
}