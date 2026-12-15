/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.NoSuchElementException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class ResultTest {

  @Test
  void attemptShouldCatchException() {
    var exception = new UnsupportedOperationException();

    var result = Result.attempt(() -> {
      throw exception;
    });

    assertThat(result).isEqualTo(Result.failure(exception));
  }

  @Test
  void attemptShouldThrowFatalException() {
    var exception = new StackOverflowError();

    assertThatThrownBy(() -> Result.attempt(() -> {
      throw exception;
    })).isSameAs(exception);
  }

  @Test
  void attemptShouldKeepInterruptedState() {
    var exception = new InterruptedException();

    var result = Result.attempt(() -> {
      throw exception;
    });

    assertThat(result).isEqualTo(Result.failure(exception));
    assertThat(Thread.currentThread().isInterrupted()).isTrue();
  }

  @Test
  void resultUnitContainsUnitValue() {
    assertThat(Result.<String>unit())
        .isEqualTo(Result.success(Unit.unit()));
  }

  @Test
  @SuppressWarnings("NullAway")
  void successRejectsNull() {
    assertThatThrownBy(() -> Result.<String, String>success(null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  @SuppressWarnings("NullAway")
  void failureRejectsNull() {
    assertThatThrownBy(() -> Result.<String, Integer>failure(null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void getOrElseThrowKeepsTheErrorInTheMessage() {
    assertThatThrownBy(() -> Result.<String, Integer>failure("not found").getOrElseThrow())
        .isInstanceOf(NoSuchElementException.class)
        .hasMessage("result is a failure: not found")
        .hasNoCause();
  }

  @Test
  void getOrElseThrowKeepsAnExceptionAsTheCause() {
    var error = new UnsupportedOperationException("not supported");

    assertThatThrownBy(() -> Result.<Throwable, Integer>failure(error).getOrElseThrow())
        .isInstanceOf(NoSuchElementException.class)
        .hasMessage("result is a failure: " + error)
        .cause().isSameAs(error);
  }

  @RepeatedTest(20)
  void canBeInitializedFromSeveralThreads() throws Exception {
    // a class is initialized once per class loader, so each repetition needs a new one
    try (var loader = new URLClassLoader(classpath(), ClassLoader.getPlatformClassLoader())) {
      var barrier = new CyclicBarrier(2);

      var result = initialize(loader, Result.class.getName(), barrier);
      var success = initialize(loader, Result.Success.class.getName(), barrier);

      // if each class needs the other one to be initialized, the threads wait for each other forever
      assertThat(CompletableFuture.allOf(result, success)).succeedsWithin(5, TimeUnit.SECONDS);
    }
  }

  private static CompletableFuture<Class<?>> initialize(
      ClassLoader loader, String name, CyclicBarrier barrier) {
    var future = new CompletableFuture<Class<?>>();
    // daemon threads, so a deadlock doesn't keep the JVM alive
    Thread.ofPlatform().daemon().start(() -> {
      try {
        // loaded before the barrier, so the threads only race to initialize it
        Class.forName(name, false, loader);
        barrier.await();
        future.complete(Class.forName(name, true, loader));
      } catch (Throwable error) {
        future.completeExceptionally(error);
      }
    });
    return future;
  }

  private static URL[] classpath() throws Exception {
    var entries = System.getProperty("java.class.path").split(File.pathSeparator, -1);
    var urls = new URL[entries.length];
    for (int i = 0; i < entries.length; i++) {
      urls[i] = Path.of(entries[i]).toUri().toURL();
    }
    return urls;
  }
}
