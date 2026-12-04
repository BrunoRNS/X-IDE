package org.xide.sockets.controllers.debug;

import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.websocket.RemoteEndpoint;
import jakarta.websocket.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.xide.protocol.SocketMessage;
import org.xide.sockets.SubmitWorkers;

class DebugClientsTest {

	@AfterEach
	@SuppressWarnings("unused")
	void reset() {
		DebugClients.reset();
	}

	@Test
	void debugEventsReachOnlyTheOwningStudent() {
		ConcurrentLinkedQueue<String> ownerFrames = new ConcurrentLinkedQueue<>();
		ConcurrentLinkedQueue<String> otherFrames = new ConcurrentLinkedQueue<>();
		Session owner = fakeSession("owner", ownerFrames);
		Session other = fakeSession("other", otherFrames);

		DebugClients.register("debug-1", owner);
		assertTrue(DebugClients.owns("debug-1", owner));
		assertFalse(DebugClients.owns("debug-1", other));

		assertTrue(SubmitWorkers.dispatchPush(SocketMessage.text("/debug/event",
				Map.of("requestId", "debug-1", "state", "output", "output", "oi", "terminal", false))));

		assertEquals(1, ownerFrames.size());
		assertTrue(otherFrames.isEmpty());
		assertTrue(DebugClients.owns("debug-1", owner));
	}

	@Test
	void terminalEventRemovesTheSubscription() {
		ConcurrentLinkedQueue<String> frames = new ConcurrentLinkedQueue<>();
		Session owner = fakeSession("owner", frames);
		DebugClients.register("debug-1", owner);

		assertTrue(SubmitWorkers.dispatchPush(SocketMessage.text("/debug/event",
				Map.of("requestId", "debug-1", "state", "terminated", "terminal", true))));

		assertEquals(1, frames.size());
		assertFalse(DebugClients.owns("debug-1", owner));
	}

	@Test
	void eventsForUnknownRequestIdsAreIgnored() {
		ConcurrentLinkedQueue<String> frames = new ConcurrentLinkedQueue<>();
		Session session = fakeSession("session", frames);

		DebugClients.register("known", session);
		assertTrue(SubmitWorkers.dispatchPush(SocketMessage.text("/debug/event",
				Map.of("requestId", "unknown", "state", "output", "output", "oi", "terminal", false))));

		assertTrue(frames.isEmpty());
		assertTrue(DebugClients.owns("known", session));
	}

	private static Session fakeSession(String id, ConcurrentLinkedQueue<String> sent) {
		RemoteEndpoint.Basic remote = (RemoteEndpoint.Basic) Proxy.newProxyInstance(
				RemoteEndpoint.Basic.class.getClassLoader(), new Class<?>[] { RemoteEndpoint.Basic.class },
				(proxy, method, args) -> {
					switch (method.getName()) {
						case "sendText" -> {
							if (args != null && args.length > 0) {
								sent.add((String) args[0]);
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
					case "getUserProperties" -> Map.of();
					case "getBasicRemote" -> remote;
					case "getRequestParameterMap" -> Map.of();
					case "hashCode" -> System.identityHashCode(proxy);
					case "equals" -> proxy == args[0];
					case "toString" -> "fake-session-" + id;
					default -> null;
				});
	}

}
