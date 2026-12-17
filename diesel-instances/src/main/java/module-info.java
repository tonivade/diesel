/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
/**
 * Purefun typeclasses instances for Diesel
 */
module com.github.tonivade.diesel.instances {

  requires transitive com.github.tonivade.diesel;
  requires transitive com.github.tonivade.purefun.typeclasses;

  requires static transitive org.jspecify;

  exports com.github.tonivade.diesel.instances;
}
