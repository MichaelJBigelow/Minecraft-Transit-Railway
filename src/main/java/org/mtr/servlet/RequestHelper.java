package org.mtr.servlet;

import org.jspecify.annotations.Nullable;
import org.mtr.MTR;
import org.mtr.libraries.okhttp3.*;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

/**
 * Sends requests to the webserver of Transport Simulation Core, which always runs on the same machine.
 */
public final class RequestHelper {

	// Redirects are followed by this class, because OkHttp would follow them to any host
	private final OkHttpClient okHttpClient = new OkHttpClient.Builder().connectTimeout(2, TimeUnit.SECONDS).writeTimeout(2, TimeUnit.SECONDS).readTimeout(2, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build();

	/**
	 * Marks a request that was forwarded for a player, so that a servlet meant only for the person at this computer can refuse it.
	 */
	public static final String FORWARDED_HEADER = "X-MTR-Forwarded";
	private static final int MAX_REDIRECTS = 5;

	/**
	 * @param url      the URL from {@link #getLocalUrl}
	 * @param content  the JSON to post, or {@code null} for a GET request
	 * @param callback called with the response body and the path that it came from, which is different from the requested path after a redirect
	 */
	public void sendRequest(HttpUrl url, @Nullable String content, @Nullable BiConsumer<String, String> callback) {
		sendRequest(url, content, callback, 0);
	}

	/**
	 * Builds the URL of an endpoint of the local webserver. The endpoint can come from any player, so it must not be able to change the host or the port.
	 *
	 * @param endpoint the path starting with a slash, with an optional query string
	 * @return the URL, or {@code null} if the webserver isn't running or if the endpoint is invalid
	 */
	@Nullable
	public static HttpUrl getLocalUrl(int port, String endpoint) {
		if (port <= 0 || port > 0xFFFF || !endpoint.startsWith("/")) {
			return null;
		}

		final HttpUrl baseUrl = new HttpUrl.Builder().scheme("http").host("localhost").port(port).build();
		final HttpUrl url = HttpUrl.parse(String.format("http://localhost:%s%s", port, endpoint));
		return url != null && isSameServer(url, baseUrl) ? url : null;
	}

	private void sendRequest(HttpUrl url, @Nullable String content, @Nullable BiConsumer<String, String> callback, int redirects) {
		final Request.Builder requestBuilder = new Request.Builder().url(url).header(FORWARDED_HEADER, "true");
		final Request request;
		if (content == null) {
			request = requestBuilder.get().build();
		} else {
			request = requestBuilder.post(RequestBody.create(content, MediaType.get("application/json"))).build();
		}

		final Call call = okHttpClient.newCall(request);
		call.enqueue(new Callback() {
			@Override
			public void onFailure(Call call, IOException e) {
				if (!(e instanceof InterruptedIOException)) {
					MTR.LOGGER.error(call.request().url(), e);
				}
			}

			@Override
			public void onResponse(Call call, Response response) {
				try (final ResponseBody responseBody = response.body()) {
					final HttpUrl redirectUrl = getRedirectUrl(response);
					if (redirectUrl != null && redirects < MAX_REDIRECTS) {
						// Only these two status codes ask for the same request to be sent again
						final boolean keepContent = response.code() == 307 || response.code() == 308;
						sendRequest(redirectUrl, keepContent ? content : null, callback, redirects + 1);
					} else if (callback != null) {
						callback.accept(responseBody.string(), response.request().url().url().getFile());
					}
				} catch (IOException e) {
					if (!(e instanceof InterruptedIOException)) {
						MTR.LOGGER.error(call.request().url(), e);
					}
				}
			}
		});
	}

	/**
	 * @return where the response redirects to, or {@code null} if it isn't a redirect or if it leads to another server
	 */
	@Nullable
	private static HttpUrl getRedirectUrl(Response response) {
		final String location = response.isRedirect() ? response.header("Location") : null;
		final HttpUrl url = response.request().url();
		final HttpUrl redirectUrl = location == null ? null : url.resolve(location);
		return redirectUrl != null && isSameServer(redirectUrl, url) ? redirectUrl : null;
	}

	private static boolean isSameServer(HttpUrl url1, HttpUrl url2) {
		return url1.scheme().equals(url2.scheme()) && url1.host().equals(url2.host()) && url1.port() == url2.port();
	}
}
