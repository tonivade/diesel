/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
/**
 * The annotation processor that generates the DSL of the interfaces annotated with
 * {@link com.github.tonivade.diesel.Diesel}.
 */
// javapoet is an automatic module
@SuppressWarnings("requires-automatic")
module com.github.tonivade.diesel.processor {

  requires transitive java.compiler;
  requires com.github.tonivade.diesel;
  requires com.palantir.javapoet;

  requires static org.jspecify;

  exports com.github.tonivade.diesel.processor;

  provides javax.annotation.processing.Processor
    with com.github.tonivade.diesel.processor.DieselAnnotationProcessor;
}
