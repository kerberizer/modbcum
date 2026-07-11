package net.idea.modbcum.r;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collections;
import java.util.Iterator;

import org.junit.Test;

import net.idea.modbcum.i.IQueryRetrieval;
import net.idea.modbcum.i.batch.DefaultBatchStatistics;
import net.idea.modbcum.i.batch.IBatchStatistics;
import net.idea.modbcum.p.batch.AbstractBatchProcessor;

public class QueryAbstractReporterTest {

    @Test
    public void headerFailureStillClosesConnection() throws Exception {
        RuntimeException headerFailure = new RuntimeException("header failed");
        TestReporter reporter = new TestReporter();
        reporter.headerFailure = headerFailure;
        CloseHandler connection = new CloseHandler();
        reporter.setConnection(connection.proxy());

        assertProcessFailure(reporter, headerFailure);

        assertNull(reporter.getConnection());
        assertEquals(1, connection.closeCalls);
    }

    @Test
    public void footerFailureIsPropagatedAfterCleanup() throws Exception {
        RuntimeException footerFailure = new RuntimeException("footer failed");
        TestReporter reporter = new TestReporter();
        reporter.footerFailure = footerFailure;
        CloseHandler connection = new CloseHandler();
        reporter.setConnection(connection.proxy());

        assertProcessFailure(reporter, footerFailure);

        assertEquals(1, reporter.batch.closeCalls);
        assertNull(reporter.getConnection());
        assertEquals(1, connection.closeCalls);
    }

    @Test
    public void processingFailureRemainsPrimaryWhenFooterAlsoFails() throws Exception {
        Exception processingFailure = new Exception("processing failed");
        RuntimeException footerFailure = new RuntimeException("footer failed");
        TestReporter reporter = new TestReporter();
        reporter.batch.failure = processingFailure;
        reporter.footerFailure = footerFailure;
        CloseHandler connection = new CloseHandler();
        reporter.setConnection(connection.proxy());

        assertProcessFailure(reporter, processingFailure);

        assertEquals(1, processingFailure.getSuppressed().length);
        assertSame(footerFailure, processingFailure.getSuppressed()[0]);
        assertEquals(1, reporter.batch.closeCalls);
        assertEquals(1, connection.closeCalls);
    }

    @Test
    public void failedInternalCloseStillDetachesConnection() throws Exception {
        TestReporter reporter = new TestReporter();
        CloseHandler connection = new CloseHandler();
        connection.failFirstClose = true;
        reporter.setConnection(connection.proxy());

        reporter.process(null);

        assertNull(reporter.getConnection());
        assertEquals(1, connection.closeCalls);
    }

    private static void assertProcessFailure(TestReporter reporter, Exception expected) throws Exception {
        try {
            reporter.process(null);
            fail("Expected reporter failure");
        } catch (Exception actual) {
            assertSame(expected, actual);
        }
    }

    private static class TestReporter extends QueryAbstractReporter<Object, IQueryRetrieval<Object>, StringBuilder> {
        private static final long serialVersionUID = 1L;
        private final TrackingBatch batch = new TrackingBatch();
        private RuntimeException headerFailure;
        private RuntimeException footerFailure;

        private TestReporter() throws Exception {
            setOutput(new StringBuilder());
        }

        @Override
        public void header(StringBuilder output, IQueryRetrieval<Object> query) {
            if (headerFailure != null)
                throw headerFailure;
        }

        @Override
        public void footer(StringBuilder output, IQueryRetrieval<Object> query) {
            if (footerFailure != null)
                throw footerFailure;
        }

        @Override
        public Object processItem(Object item) {
            return item;
        }

        @Override
        protected AbstractBatchProcessor<IQueryRetrieval<Object>, Object> createBatch(IQueryRetrieval<Object> query) {
            return batch;
        }
    }

    private static class TrackingBatch extends AbstractBatchProcessor<IQueryRetrieval<Object>, Object> {
        private static final long serialVersionUID = 1L;
        private int closeCalls;
        private Exception failure;

        @Override
        public IBatchStatistics process(IQueryRetrieval<Object> target) throws Exception {
            if (failure != null)
                throw failure;
            DefaultBatchStatistics stats = new DefaultBatchStatistics();
            stats.setRecords(IBatchStatistics.RECORDS_STATS.RECORDS_READ, 1);
            return stats;
        }

        @Override
        public Iterator<Object> getIterator(IQueryRetrieval<Object> target) {
            return Collections.emptyList().iterator();
        }

        @Override
        public void close() {
            closeCalls++;
        }
    }

    private static class CloseHandler implements InvocationHandler {
        private int closeCalls;
        private boolean closed;
        private boolean failFirstClose;

        private Connection proxy() {
            return Connection.class.cast(Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[] { Connection.class }, this));
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("close".equals(method.getName())) {
                closeCalls++;
                if (failFirstClose && closeCalls == 1)
                    throw new SQLException("close failed");
                closed = true;
                return null;
            }
            if ("isClosed".equals(method.getName()))
                return closed;
            return defaultValue(method.getReturnType());
        }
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
