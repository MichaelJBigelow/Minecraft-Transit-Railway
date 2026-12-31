package org.mtr.test;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mtr.libraries.okhttp3.HttpUrl;
import org.mtr.servlet.RequestHelper;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Checks that a request forwarded for a player can only reach the local webserver.
 */
public final class RequestHelperTest {

	private HttpServer webserver;
	private HttpServer otherServer;
	private final AtomicInteger otherServerRequests = new AtomicInteger();
	private final AtomicInteger forwardedRequests = new AtomicInteger();

	@BeforeEach
	public void startServers() throws IOException {
		webserver = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		otherServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		addResponse("/page", 200, null, "page");
		addResponse("/same", 302, "/page?a=b", "");
		addResponse("/loop", 302, "/loop", "loop");
		addResponse("/other", 302, "http://localhost:" + otherServer.getAddress().getPort() + "/", "stopped");
		otherServer.createContext("/", exchange -> {
			otherServerRequests.incrementAndGet();
			exchange.sendResponseHeaders(200, -1);
			exchange.close();
		});
		webserver.start();
		otherServer.start();
	}

	@AfterEach
	public void stopServers() {
		webserver.stop(0);
		otherServer.stop(0);
	}

	@Test
	public void endpointCannotChangeTheServer() {
		for (final String endpoint : new String[]{"", "@example.com/", ".example.com/", "0/", ":80@example.com/", "example.com", "\\example.com", "?a", "#a", " /a"}) {
			Assertions.assertNull(RequestHelper.getLocalUrl(8888, endpoint), endpoint);
		}

		for (final String endpoint : new String[]{"/", "/a/b.js?c=d&e=%20", "//example.com/", "/@example.com", "/\\example.com", "/http://example.com", "/../../a"}) {
			final HttpUrl url = RequestHelper.getLocalUrl(8888, endpoint);
			Assertions.assertNotNull(url, endpoint);
			Assertions.assertEquals("localhost", url.host(), endpoint);
			Assertions.assertEquals(8888, url.port(), endpoint);
		}

		Assertions.assertEquals("http://localhost:8888/a/b.js?c=d&e=%20", String.valueOf(RequestHelper.getLocalUrl(8888, "/a/b.js?c=d&e=%20")));
	}

	@Test
	public void webserverThatIsNotRunningHasNoUrl() {
		Assertions.assertNull(RequestHelper.getLocalUrl(-1, "/"));
		Assertions.assertNull(RequestHelper.getLocalUrl(0, "/"));
		Assertions.assertNull(RequestHelper.getLocalUrl(0x10000, "/"));
	}

	@Test
	public void redirectsStayOnTheSameServer() throws Exception {
		Assertions.assertEquals("page /page", request("/page"));
		Assertions.assertEquals("page /page?a=b", request("/same"));
		Assertions.assertEquals("loop /loop", request("/loop"));
		Assertions.assertEquals("stopped /other", request("/other"));
		Assertions.assertEquals(0, otherServerRequests.get());
	}

	@Test
	public void requestsAreMarkedAsForwarded() throws Exception {
		request("/same");
		Assertions.assertEquals(2, forwardedRequests.get(), "both the request and the redirect should have the header");
	}

	private String request(String endpoint) throws Exception {
		final CompletableFuture<String> completableFuture = new CompletableFuture<>();
		new RequestHelper().sendRequest(RequestHelper.getLocalUrl(webserver.getAddress().getPort(), endpoint), null, (response, path) -> completableFuture.complete(response + " " + path));
		return completableFuture.get(10, TimeUnit.SECONDS);
	}

	private void addResponse(String path, int status, String location, String content) {
		webserver.createContext(path, exchange -> {
			if (exchange.getRequestHeaders().containsKey(RequestHelper.FORWARDED_HEADER)) {
				forwardedRequests.incrementAndGet();
			}
			if (location != null) {
				exchange.getResponseHeaders().add("Location", location);
			}
			final byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
	}
}
