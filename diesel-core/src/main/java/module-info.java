/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
/**
 * A library to write programs as values and run them later, with typed errors and structured concurrency.
 */
// purefun-annotation and pcollections are automatic modules, and diesel-test isn't compiled with
// diesel-core
@SuppressWarnings({"requires-automatic", "requires-transitive-automatic", "module"})
module com.github.tonivade.diesel {

  // Kind is a supertype of Program, Resource and Source
  requires transitive com.github.tonivade.purefun.annotation;
  requires org.pcollections;

  requires static transitive org.jspecify;
  // for the Generated annotation in the code of the annotation processor
  requires static transitive java.compiler;

  exports com.github.tonivade.diesel;
  exports com.github.tonivade.diesel.function;
  exports com.github.tonivade.diesel.internal to com.github.tonivade.diesel.test;
}
