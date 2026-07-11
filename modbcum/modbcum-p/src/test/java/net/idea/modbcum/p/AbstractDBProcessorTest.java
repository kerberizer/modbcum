package net.idea.modbcum.p;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.junit.Test;

public class AbstractDBProcessorTest {

    @Test
    public void detachesOwnedConnectionWhenCloseFails() throws Exception {
        FailingCloseHandler handler = new FailingCloseHandler();
        Connection connection = proxy(Connection.class, handler);
        TestProcessor processor = new TestProcessor();
        processor.setConnection(connection);

        try {
            processor.close();
        } catch (SQLException expected) {
        }

        assertNull(processor.getConnection());
        assertEquals(1, handler.closeCalls);
    }

    @Test
    public void detachesExternallyOwnedConnectionWithoutClosingIt() throws Exception {
        CountingCloseHandler handler = new CountingCloseHandler();
        Connection connection = proxy(Connection.class, handler);
        TestProcessor processor = new TestProcessor();
        processor.setCloseConnection(false);
        processor.setConnection(connection);

        processor.close();

        assertNull(processor.getConnection());
        assertEquals(0, handler.closeCalls);
    }

    @Test
    public void replacesOwnedConnectionWhenOldCloseFails() throws Exception {
        FailingCloseHandler oldHandler = new FailingCloseHandler();
        Connection oldConnection = proxy(Connection.class, oldHandler);
        Connection newConnection = proxy(Connection.class, new CountingCloseHandler());
        TestProcessor processor = new TestProcessor();
        processor.setConnection(oldConnection);

        processor.setConnection(newConnection);

        assertSame(newConnection, processor.getConnection());
        assertEquals(1, oldHandler.closeCalls);
    }

    @Test
    public void detachesWithNullWhenOwnedConnectionCloseFails() throws Exception {
        FailingCloseHandler handler = new FailingCloseHandler();
        TestProcessor processor = new TestProcessor();
        processor.setConnection(proxy(Connection.class, handler));

        processor.setConnection(null);

        assertNull(processor.getConnection());
        assertEquals(1, handler.closeCalls);
    }

    private static class TestProcessor extends AbstractDBProcessor<Object, Object> {
        private static final long serialVersionUID = 1L;

        private TestProcessor() {
            logger = Logger.getAnonymousLogger();
            logger.setUseParentHandlers(false);
            logger.setLevel(Level.OFF);
        }

        @Override
        public Object process(Object target) {
            return target;
        }
    }

    private static class CountingCloseHandler implements InvocationHandler {
        protected int closeCalls;
        protected boolean closed;

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("close".equals(method.getName())) {
                closeCalls++;
                closed = true;
                return null;
            }
            if ("isClosed".equals(method.getName()))
                return closed;
            if ("toString".equals(method.getName()))
                return "connection";
            return defaultValue(method.getReturnType());
        }
    }

    private static class FailingCloseHandler extends CountingCloseHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("close".equals(method.getName()) && closeCalls++ == 0)
                throw new SQLException("close failed");
            if ("close".equals(method.getName())) {
                closed = true;
                return null;
            }
            return super.invoke(proxy, method, args);
        }
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler));
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive())
            return null;
        if (Boolean.TYPE.equals(type))
            return false;
        if (Integer.TYPE.equals(type))
            return 0;
        if (Long.TYPE.equals(type))
            return 0L;
        return 0;
    }
}
