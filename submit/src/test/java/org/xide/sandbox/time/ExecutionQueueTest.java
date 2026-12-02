package org.xide.sandbox.time;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExecutionQueueTest {

	@Test
	void runsTasksInFifoOrder() throws Exception {
		try (ExecutionQueue queue = new ExecutionQueue(4)) {
			List<String> order = new CopyOnWriteArrayList<>();
			queue.submit(() -> {
				order.add("first");
				return null;
			});
			queue.submit(() -> {
				order.add("second");
				return null;
			});
			assertEquals(List.of("first", "second"), order);
		}
	}

	@Test
	void neverRunsTwoTasksAtTheSameTime() throws Exception {
		ExecutorService callers = Executors.newFixedThreadPool(2);
		try (ExecutionQueue queue = new ExecutionQueue(4)) {
			CountDownLatch firstStarted = new CountDownLatch(1);
			CountDownLatch releaseFirst = new CountDownLatch(1);
			CountDownLatch bothFinished = new CountDownLatch(2);
			CountDownLatch secondStarted = new CountDownLatch(1);

			Runnable firstCaller = () -> submit(queue, () -> {
				firstStarted.countDown();
				releaseFirst.await();
				return null;
			}, bothFinished);
			Runnable secondCaller = () -> submit(queue, () -> {
				secondStarted.countDown();
				return null;
			}, bothFinished);

			callers.execute(firstCaller);
			assertTrue(firstStarted.await(5, TimeUnit.SECONDS));
			callers.execute(secondCaller);

			assertFalse(secondStarted.await(200, TimeUnit.MILLISECONDS), "the second task started while the first ran");
			releaseFirst.countDown();
			assertTrue(bothFinished.await(5, TimeUnit.SECONDS));
			assertTrue(secondStarted.await(5, TimeUnit.SECONDS));
		}
		finally {
			callers.shutdownNow();
		}
	}

	static void submit(ExecutionQueue queue, Callable<Void> task, CountDownLatch finished) {
		try {
			queue.submit(task);
		}
		catch (InterruptedException error) {
			Thread.currentThread().interrupt();
		}
		finally {
			finished.countDown();
		}
	}

}
