module com.github.tonivade.diesel.processor {

  requires static transitive org.jspecify;

  requires java.compiler;
  requires com.github.tonivade.diesel;
  requires transitive com.palantir.javapoet;

  exports com.github.tonivade.diesel.processor;

  provides javax.annotation.processing.Processor
    with com.github.tonivade.diesel.processor.DieselAnnotationProcessor;
}