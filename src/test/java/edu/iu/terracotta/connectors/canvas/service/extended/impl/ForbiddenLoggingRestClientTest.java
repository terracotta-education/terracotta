package edu.iu.terracotta.connectors.canvas.service.extended.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationFactory;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import edu.ksu.canvas.exception.ObjectNotFoundException;
import edu.ksu.canvas.exception.ThrottlingException;
import edu.ksu.canvas.net.Response;
import edu.ksu.canvas.net.RestClient;
import edu.ksu.canvas.oauth.OauthToken;

public class ForbiddenLoggingRestClientTest {

    private static final String URL = "https://canvas.example.com/api/v1/courses/1/assignments/2";
    private static final String LIBRARY_LOGGER = "edu.ksu.canvas.net.SimpleRestClient";

    private RestClient delegate;
    private OauthToken token;
    private ForbiddenLoggingRestClient client;
    private CapturingAppender appender;

    @BeforeEach
    public void beforeEach() {
        delegate = mock(RestClient.class);
        token = mock(OauthToken.class);
        client = new ForbiddenLoggingRestClient(delegate);

        appender = new CapturingAppender();
        appender.start();
        rootConfiguration().getRootLogger().addAppender(appender, Level.ALL, null);
        loggerContext().updateLoggers();
    }

    @AfterEach
    public void afterEach() {
        rootConfiguration().getRootLogger().removeAppender(appender.getName());
        loggerContext().updateLoggers();
        appender.stop();
    }

    @Test
    public void testPassesResponsesThrough() throws IOException {
        Response response = new Response();
        when(delegate.sendJsonPut(token, URL, "{}", 1, 2)).thenReturn(response);

        assertSame(response, client.sendJsonPut(token, URL, "{}", 1, 2));
        assertTrue(appender.messages().isEmpty());
    }

    @Test
    public void testDelegatesEveryCall() throws IOException {
        Map<String, List<String>> params = Collections.emptyMap();
        InputStream in = InputStream.nullInputStream();

        client.sendApiGet(token, URL, 1, 2);
        client.sendJsonPost(token, URL, "{}", 1, 2);
        client.sendApiPost(token, URL, params, 1, 2);
        client.sendApiPostFile(token, URL, params, "file", "/tmp/file", in, 1, 2);
        client.sendApiDelete(token, URL, params, 1, 2);
        client.sendApiPut(token, URL, params, 1, 2);
        client.sendUpload(URL, params, in, "file", 1, 2);

        verify(delegate).sendApiGet(token, URL, 1, 2);
        verify(delegate).sendJsonPost(token, URL, "{}", 1, 2);
        verify(delegate).sendApiPost(token, URL, params, 1, 2);
        verify(delegate).sendApiPostFile(token, URL, params, "file", "/tmp/file", in, 1, 2);
        verify(delegate).sendApiDelete(token, URL, params, 1, 2);
        verify(delegate).sendApiPut(token, URL, params, 1, 2);
        verify(delegate).sendUpload(URL, params, in, "file", 1, 2);
    }

    @Test
    public void testLogsAPermissionDenialAsRefusedAndRethrows() throws IOException {
        ThrottlingException thrown = new ThrottlingException("user not authorized to perform that action", URL);
        when(delegate.sendJsonPut(any(), anyString(), anyString(), anyInt(), anyInt())).thenThrow(thrown);

        ThrottlingException caught = assertThrows(ThrottlingException.class, () -> client.sendJsonPut(token, URL, "{}", 1, 2));

        assertSame(thrown, caught);
        assertEquals(
            List.of("Canvas refused this request (403 Forbidden): [user not authorized to perform that action]. Requested URL: [" + URL + "]"),
            appender.messages()
        );
    }

    @Test
    public void testLogsARateLimitAsRateLimited() throws IOException {
        when(delegate.sendApiGet(any(), anyString(), anyInt(), anyInt()))
            .thenThrow(new ThrottlingException("403 Forbidden (Rate Limit Exceeded)", URL));

        assertThrows(ThrottlingException.class, () -> client.sendApiGet(token, URL, 1, 2));

        assertEquals(List.of("Canvas has rate limited this request. Requested URL: [" + URL + "]"), appender.messages());
    }

    @Test
    public void testLogsAForbiddenWithNoMessage() throws IOException {
        when(delegate.sendApiGet(any(), anyString(), anyInt(), anyInt())).thenThrow(new ThrottlingException(null, URL));

        assertThrows(ThrottlingException.class, () -> client.sendApiGet(token, URL, 1, 2));

        assertEquals(List.of("Canvas refused this request (403 Forbidden): [null]. Requested URL: [" + URL + "]"), appender.messages());
    }

    @Test
    public void testLeavesOtherCanvasErrorsAlone() throws IOException {
        when(delegate.sendApiGet(any(), anyString(), anyInt(), anyInt())).thenThrow(new ObjectNotFoundException("not found", URL));

        assertThrows(ObjectNotFoundException.class, () -> client.sendApiGet(token, URL, 1, 2));

        assertTrue(appender.messages().isEmpty());
    }

    // log4j2.xml loaded into a logging context of its own: the global one can be reconfigured by
    // whatever test ran before this one
    @Test
    public void testLog4jConfigDropsTheLibrarysThrottledLine() throws IOException {
        LoggerContext context = new LoggerContext("ForbiddenLoggingRestClientTest");

        try (InputStream config = getClass().getClassLoader().getResourceAsStream("log4j2.xml")) {
            Configuration configuration = ConfigurationFactory.getInstance().getConfiguration(context, new ConfigurationSource(config));
            context.start(configuration);

            CapturingAppender configAppender = new CapturingAppender();
            configAppender.start();
            configuration.getRootLogger().addAppender(configAppender, Level.ALL, null);
            context.updateLoggers();

            org.apache.logging.log4j.Logger libraryLogger = context.getLogger(LIBRARY_LOGGER);
            libraryLogger.error("Canvas has throttled this request. Requested URL: " + URL);
            libraryLogger.error("Object not found in Canvas. Requested URL: " + URL);

            assertEquals(List.of("Object not found in Canvas. Requested URL: " + URL), configAppender.messages());
        } finally {
            context.stop();
        }
    }

    private static LoggerContext loggerContext() {
        return (LoggerContext) LogManager.getContext(false);
    }

    private static Configuration rootConfiguration() {
        return loggerContext().getConfiguration();
    }

    private static class CapturingAppender extends AbstractAppender {

        private final List<String> messages = Collections.synchronizedList(new ArrayList<>());

        CapturingAppender() {
            super("ForbiddenLoggingRestClientTestAppender", null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            String loggerName = event.getLoggerName();

            if (loggerName.equals(ForbiddenLoggingRestClient.class.getName()) || loggerName.equals(LIBRARY_LOGGER)) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        }

        List<String> messages() {
            return List.copyOf(messages);
        }

    }

}
