/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CancelTokenTest {

  @Test
  void aTokenIsWithinItselfAndItsAncestors() {
    var root = CancelToken.newRoot();
    var child = root.newChild();
    var grandchild = child.newChild();

    assertThat(grandchild.isWithin(grandchild)).isTrue();
    assertThat(grandchild.isWithin(child)).isTrue();
    assertThat(grandchild.isWithin(root)).isTrue();
    assertThat(root.isWithin(child)).isFalse();
    assertThat(child.isWithin(CancelToken.newRoot())).isFalse();
  }

  @Test
  void aDetachedTokenNoLongerKeepsItsAncestors() {
    var root = CancelToken.newRoot();
    var child = root.newChild();

    // called once its program has finished: a fiber that is kept doesn't keep the ancestors
    child.detachFromParent();

    assertThat(child.isWithin(root)).isFalse();
    assertThat(child.isWithin(child)).isTrue();
  }
}
