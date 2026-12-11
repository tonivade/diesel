/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */

/**
 * Functional interfaces used by the diesel API.
 *
 * <p>{@link CheckedSupplier} and {@link CheckedRunnable} are like
 * {@link java.util.function.Supplier} and {@link Runnable}, but they can throw checked exceptions.
 * The {@code Finisher} interfaces, from {@link Finisher2} to {@link Finisher9}, combine the
 * results of several programs into one, as in {@code zip} and {@code parZip}.
 */
@NullMarked
package com.github.tonivade.diesel.function;

import org.jspecify.annotations.NullMarked;
