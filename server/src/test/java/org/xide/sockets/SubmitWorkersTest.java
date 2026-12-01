package org.xide.sockets;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.websocket.RemoteEndpoint;
import jakarta.websocket.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;

class SubmitWorkersTest {

	@AfterEach
	void reset() {
		SubmitWorkers.reset();
	}

	@Test
	void pinsTheFirstAuthenticatedAddressForTheProcessLifetime() {
		Session first = fakeSession("first", "10.0.0.1", new ConcurrentLinkedQueue<>(), new CountDownLatch(0));
		Session sameAddress = fakeSession("same", "10.0.0.1", new ConcurrentLinkedQueue<>(), new CountDownLatch(0));
		Session otherAddress = fakeSession("other", "10.0.0.2", new ConcurrentLinkedQueue<>(), new CountDownLatch(0));

		assertTrue(SubmitWorkers.register(first));
		assertTrue(SubmitWorkers.authenticate(first));
		assertEquals("10.0.0.1", SubmitWorkers.pinnedAddress());

		assertFalse(SubmitWorkers.register(otherAddress));
		assertFalse(SubmitWorkers.register(sameAddress), "only one worker is accepted at a time");
		SubmitWorkers.unregister(first);
		assertFalse(SubmitWorkers.register(otherAddress), "the pin survives a disconnect");
		assertTrue(SubmitWorkers.register(sameAddress), "the pinned IP may reconnect");
		assertTrue(SubmitWorkers.authenticate(sameAddress));

		SubmitWorkers.unregister(sameAddress);
		SubmitWorkers.reset();
		assertTrue(SubmitWorkers.register(otherAddress));
	}

	@Test
	void correlatesResponsesByRoute() throws Exception {
		ConcurrentLinkedQueue<String> sent = new ConcurrentLinkedQueue<>();
		CountDownLatch sendSignal = new CountDownLatch(1);
		Session worker = fakeSession("worker", "10.0.0.1", sent, sendSignal);
		SubmitWorkers.register(worker);
		SubmitWorkers.authenticate(worker);

		ExecutorService caller = Executors.newSingleThreadExecutor();
		try {
			CompletableFuture<SocketMessage> response = CompletableFuture
				.supplyAsync(() -> SubmitWorkers.request("/test", Map.of("code", "x"), 5_000), caller);

			assertTrue(sendSignal.await(5, TimeUnit.SECONDS), "the worker request was not sent");
			String requestJson = sent.peek();
			assertNotNull(requestJson);
			assertEquals("/test", SocketMessageCodec.decode(requestJson).route());

			SubmitWorkers.complete(SocketMessage.textResponse("/test", "pong"));
			SocketMessage answer = response.get(5, TimeUnit.SECONDS);
			assertEquals("pong", answer.payload().asText());
		}
		finally {
			caller.shutdownNow();
		}
	}

	@Test
	void correlatesConcurrentRequestsOnTheSameRouteById() throws Exception {
		ConcurrentLinkedQueue<String> sent = new ConcurrentLinkedQueue<>();
		CountDownLatch twoSends = new CountDownLatch(2);
		Session worker = fakeSession("worker", "10.0.0.1", sent, twoSends);
		SubmitWorkers.register(worker);
		SubmitWorkers.authenticate(worker);

		ExecutorService caller = Executors.newFixedThreadPool(2);
		try {
			CompletableFuture<SocketMessage> first = CompletableFuture
				.supplyAsync(() -> SubmitWorkers.request("/test", Map.of("n", 1), 5_000), caller);
			CompletableFuture<SocketMessage> second = CompletableFuture
				.supplyAsync(() -> SubmitWorkers.request("/test", Map.of("n", 2), 5_000), caller);

			assertTrue(twoSends.await(5, TimeUnit.SECONDS), "the worker requests were not sent");
			List<String> frames = new ArrayList<>(sent);
			assertEquals(2, frames.size());
			String firstId = SocketMessageCodec.decode(frames.get(0)).requestId();
			String secondId = SocketMessageCodec.decode(frames.get(1)).requestId();
			assertNotNull(firstId);
			assertNotEquals(firstId, secondId);

			// Answer the second request first: correlation must follow the id, not
			// arrival order.
			SubmitWorkers.complete(SocketMessage.response("/test", SocketMessageCodec.toJsonNode("two"), secondId));
			SubmitWorkers.complete(SocketMessage.response("/test", SocketMessageCodec.toJsonNode("one"), firstId));

			assertEquals("two", second.get(5, TimeUnit.SECONDS).payload().asText());
			assertEquals("one", first.get(5, TimeUnit.SECONDS).payload().asText());
		}
		finally {
			caller.shutdownNow();
		}
	}

	@Test
	void errorPayloadFailsThePendingRequest() throws Exception {
		ConcurrentLinkedQueue<String> sent = new ConcurrentLinkedQueue<>();
		CountDownLatch sendSignal = new CountDownLatch(1);
		Session worker = fakeSession("worker", "10.0.0.1", sent, sendSignal);
		SubmitWorkers.register(worker);
		SubmitWorkers.authenticate(worker);

		ExecutorService caller = Executors.newSingleThreadExecutor();
		try {
			CompletableFuture<SocketMessage> response = CompletableFuture
				.supplyAsync(() -> SubmitWorkers.request("/submit", Map.of("code", "x"), 5_000), caller);
			assertTrue(sendSignal.await(5, TimeUnit.SECONDS));
			String requestId = SocketMessageCodec.decode(sent.peek()).requestId();

			SubmitWorkers.complete(SocketMessage.errorResponse("/submit", "worker exploded", requestId));

			ExecutionException failure = assertThrows(ExecutionException.class,
					() -> response.get(5, TimeUnit.SECONDS));
			assertEquals("worker exploded", failure.getCause().getMessage());
		}
		finally {
			caller.shutdownNow();
		}
	}

	@Test
	void debugEventsReachOnlyTheOwningStudent() {
		ConcurrentLinkedQueue<String> ownerFrames = new ConcurrentLinkedQueue<>();
		ConcurrentLinkedQueue<String> otherFrames = new ConcurrentLinkedQueue<>();
		Session owner = fakeSession("owner", "10.0.0.1", ownerFrames, new CountDownLatch(0));
		Session other = fakeSession("other", "10.0.0.2", otherFrames, new CountDownLatch(0));

		SubmitWorkers.registerDebug("debug-1", owner);
		assertTrue(SubmitWorkers.ownsDebug("debug-1", owner));
		assertFalse(SubmitWorkers.ownsDebug("debug-1", other));

		SubmitWorkers.forwardDebugEvent(SocketMessage.response("/debug/event",
				SocketMessageCodec.toJsonNode(Map.of("requestId", "debug-1", "terminal", true)), null));

		assertEquals(1, ownerFrames.size());
		assertTrue(otherFrames.isEmpty());
		assertFalse(SubmitWorkers.ownsDebug("debug-1", owner), "a terminal event removes the subscription");
	}

	private static Session fakeSession(String id, String address, ConcurrentLinkedQueue<String> sent,
			CountDownLatch sendSignal) {
		RemoteEndpoint.Basic remote = (RemoteEndpoint.Basic) Proxy.newProxyInstance(
				RemoteEndpoint.Basic.class.getClassLoader(), new Class<?>[] { RemoteEndpoint.Basic.class },
				(proxy, method, args) -> {
					switch (method.getName()) {
						case "sendText" -> {
							if (args != null && args.length > 0) {
								sent.add((String) args[0]);
								sendSignal.countDown();
							}
						}
						case "hashCode" -> {
							return System.identityHashCode(proxy);
						}
						case "equals" -> {
							return proxy == args[0];
						}
						case "toString" -> {
							return "fake-remote";
						}
						default -> {
						}
					}
					return null;
				});
		return (Session) Proxy.newProxyInstance(Session.class.getClassLoader(), new Class<?>[] { Session.class },
				(proxy, method, args) -> switch (method.getName()) {
					case "getId" -> id;
					case "isOpen" -> true;
					case "getUserProperties" -> Map.of("remoteAddress", address);
					case "getBasicRemote" -> remote;
					case "getRequestParameterMap" -> Map.of();
					case "hashCode" -> System.identityHashCode(proxy);
					case "equals" -> proxy == args[0];
					case "toString" -> "fake-session-" + id;
					default -> null;
				});
	}

}
