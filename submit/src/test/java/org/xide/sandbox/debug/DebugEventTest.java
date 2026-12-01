package org.xide.sandbox.debug;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DebugEventTest {

	@Test
	void onlyTheEndEventsAreTerminal() {
		assertFalse(DebugEvent.started("id").terminal());
		assertFalse(DebugEvent.stopped("id", 1, "breakpoint").terminal());
		assertFalse(DebugEvent.continued("id").terminal());
		assertFalse(DebugEvent.output("id", "line").terminal());
		assertTrue(DebugEvent.terminated("id").terminal());
		assertTrue(DebugEvent.timeout("id").terminal());
		assertTrue(DebugEvent.error("id", "boom").terminal());
	}

	@Test
	void timeoutExplainsThatNoBreakpointWasReached() {
		DebugEvent event = DebugEvent.timeout("id");
		assertEquals("timeout", event.state());
		assertEquals("Tempo limite de execução atingido sem ponto de parada", event.message());
	}

}
