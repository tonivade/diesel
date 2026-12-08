///usr/bin/env jbang "$0" "$@" ; exit $?
//DEPS com.github.tonivade:diesel:0.16-SNAPSHOT

/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package examples;

import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Combine.traverse;
import static com.github.tonivade.diesel.Concurrent.fork;
import static com.github.tonivade.diesel.Program.sleep;
import static com.github.tonivade.diesel.Program.task;

import com.github.tonivade.diesel.CountDownLatch;
import com.github.tonivade.diesel.Delay;
import com.github.tonivade.diesel.Fiber;
import com.github.tonivade.diesel.Program;
import com.github.tonivade.diesel.Unit;

import java.util.List;

/**
 * Demonstrates coordinating concurrent workers with a countdown latch.
 *
 * <p>All workers are started concurrently. Each worker decrements the latch
 * when it finishes, and the main program waits until every worker has
 * completed before continuing.
 */
public class CountDownLatchExample {

  private static final List<Integer> WORKERS = List.of(1, 2, 3);

  public static void main(String... args) {
    program().evalOrElseThrow();

    IO.println();
    IO.println("All workers completed");
  }

  static Program<Void, Throwable, ?> program() {
    return pipe(
        CountDownLatch.<Void, Throwable>make(WORKERS.size()),
        latch -> pipe(
            traverse(id -> fork(worker(latch, id)), WORKERS),
            workers -> pipe(
                task(() -> IO.println("Waiting for workers...")),
                _ -> latch.await(),
                _ -> traverse(Fiber::join, workers),
                _ -> task(() -> IO.println("All workers have finished"))
            )
        )
    );
  }

  private static Program<Void, Throwable, Unit> worker(CountDownLatch latch, int id) {
    return pipe(
        task(() -> IO.println("Worker " + id + " started")),
        _ -> sleep(Delay.ofMillis(300L * id)),
        _ -> task(() -> IO.println("Worker " + id + " finished")),
        _ -> latch.countDown()
    );
  }
}
