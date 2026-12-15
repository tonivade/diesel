/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */

/**
 * Annotation processor that generates the DSL of the interfaces annotated with
 * {@link com.github.tonivade.diesel.Diesel}.
 *
 * <p>It's published in its own artifact, {@code diesel-processor}, which is only needed in the
 * annotation processor path of the compiler: the generated code depends only on the library.
 *
 * <p>For each annotated interface, {@link DieselAnnotationProcessor} generates another one, in the
 * same package, with a static method for each operation that returns it as a
 * {@link com.github.tonivade.diesel.Program}.
 *
 * <p>The processor supports the incremental compilation of Gradle. If an annotated interface
 * inherits methods from another one, compile with {@code -parameters}: otherwise, an incremental
 * build can lose the names of their parameters in the generated code.
 */
@NullMarked
package com.github.tonivade.diesel.processor;

import org.jspecify.annotations.NullMarked;
