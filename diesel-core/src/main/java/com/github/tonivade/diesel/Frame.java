/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import java.util.function.Consumer;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

/**
 * Continuation frames used by {@link Interpreter#run(Program, Object, CancelToken)}.
 */
sealed interface Frame {

  final class Region {}

  record TransformFrame(
    Function<Result<?, ?>, Result<?, ?>> transform) implements Frame {
  }

  // a null branch means that side isn't handled: the result goes on as it is, like a flatMap with a
  // failure or a flatMapError with a success, without wrapping it again in a new program
  record FoldFrame(
    @Nullable Function<Object, Program<?, ?, ?>> onFailure,
    @Nullable Function<Object, Program<?, ?, ?>> onSuccess) implements Frame {
  }

  record CatchFrame(Function<Throwable, Program<?, ?, ?>> recover) implements Frame {}

  record FinalizerFrame(Function<Outcome<?, ?>, Program<?, Void, ?>> finalizer) implements Frame {}

  // marks the end of an uncancelable region
  record UnmaskFrame(Region region) implements Frame {}

  record RemaskFrame(Region region) implements Frame {}

  record LocalFrame(@Nullable Object previous) implements Frame {}

  // marks the evaluation that runs a memoized program for the others: it does nothing, except when
  // a fatal error leaves the interpreter, which skips the finalizers, so this one tells the others
  record LeaderFrame(Consumer<Throwable> onFatal) implements Frame {}

  static TransformFrame transform(Function<Result<?, ?>, Result<?, ?>> transform) {
    return new TransformFrame(transform);
  }

  static FoldFrame fold(
      @Nullable Function<Object, Program<?, ?, ?>> onFailure,
      @Nullable Function<Object, Program<?, ?, ?>> onSuccess) {
    return new FoldFrame(onFailure, onSuccess);
  }

  static CatchFrame catch_(Function<Throwable, Program<?, ?, ?>> recover) {
    return new CatchFrame(recover);
  }

  static FinalizerFrame finalizer(Function<Outcome<?, ?>, Program<?, Void, ?>> finalizer) {
    return new FinalizerFrame(finalizer);
  }

  static UnmaskFrame unmask(Region region) {
    return new UnmaskFrame(region);
  }

  static RemaskFrame remask(Region region) {
    return new RemaskFrame(region);
  }

  static LocalFrame local(@Nullable Object previous) {
    return new LocalFrame(previous);
  }

  static LeaderFrame leader(Consumer<Throwable> onFatal) {
    return new LeaderFrame(onFatal);
  }
}
