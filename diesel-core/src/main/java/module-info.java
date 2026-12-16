module com.github.tonivade.diesel {

  requires static com.github.tonivade.purefun.annotation;

  requires transitive org.pcollections;
  requires transitive static org.jspecify;

  exports com.github.tonivade.diesel;
  exports com.github.tonivade.diesel.function;
  exports com.github.tonivade.diesel.internal to com.github.tonivade.diesel.test;
}