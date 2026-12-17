module com.github.tonivade.diesel.processor {

  requires transitive java.compiler;
  requires com.github.tonivade.diesel;
  requires com.palantir.javapoet;

  requires static org.jspecify;

  exports com.github.tonivade.diesel.processor;

  provides javax.annotation.processing.Processor
    with com.github.tonivade.diesel.processor.DieselAnnotationProcessor;
}
