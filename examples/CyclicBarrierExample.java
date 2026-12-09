///usr/bin/env jbang "$0" "$@" ; exit $?
//DEPS com.github.tonivade:diesel:0.16-SNAPSHOT

/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package examples;

import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Concurrent.parAll;
import static com.github.tonivade.diesel.Program.sleep;
import static com.github.tonivade.diesel.Program.suspend;
import static com.github.tonivade.diesel.Program.task;
import static com.github.tonivade.diesel.Program.unit;

import com.github.tonivade.diesel.CyclicBarrier;
import com.github.tonivade.diesel.Delay;
import com.github.tonivade.diesel.Program;
import com.github.tonivade.diesel.Unit;

import java.util.List;

/**
 * Demonstrates running concurrent workers in phases with a cyclic barrier.
 *
 * <p>Each worker runs the same phases, taking a different time for each one. At the end of a
 * phase, a worker waits at the barrier until all the others have finished it too, so no worker
 * starts a phase before the previous one is complete. The same barrier is reused for every phase.
 */
public class CyclicBarrierExample {

  private static final List<Integer> WORKERS = List.of(1, 2, 3);
  private static final int PHASES = 3;

  public static void main(String... args) {
    program().evalOrElseThrow();

    IO.println();
    IO.println("All phases completed");
  }

  static Program<Void, Void, ?> program() {
    return pipe(
        CyclicBarrier.make(WORKERS.size()),
        barrier -> parAll(WORKERS.stream().map(id -> worker(barrier, id, 1)).toList())
    );
  }

  private static Program<Void, Void, Unit> worker(CyclicBarrier barrier, int id, int phase) {
    if (phase > PHASES) {
      return unit();
    }
    return pipe(
        task(() -> IO.println("Worker " + id + " started phase " + phase)),
        _ -> sleep(Delay.ofMillis(100L * id)),
        _ -> task(() -> IO.println("Worker " + id + " finished phase " + phase)),
        // waits for the other workers before starting the next phase
        _ -> barrier.await(),
        _ -> suspend(() -> worker(barrier, id, phase + 1))
    );
  }
}
