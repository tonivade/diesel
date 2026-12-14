/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.examples;

import static com.github.tonivade.diesel.examples.Game.game;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

import com.github.tonivade.diesel.Console;
import com.github.tonivade.diesel.Random;

import java.io.EOFException;

import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoSettings;

@MockitoSettings
class GameTest {

  @Test
  void testWin(@Mock Game.GameContext context, @Mock Console.Service console, @Mock Random.Service random) throws EOFException {
    when(context.console())
      .thenReturn(console);
    when(context.random())
      .thenReturn(random);
    when(random.nextInt(10)).thenReturn(3);
    when(console.readLine()).thenReturn("y", "1", "2", "3");

    game().eval(context);

    var inOrder = inOrder(console);
    inOrder.verify(console).writeLine("Do you want to play a game? (Y/y)");
    inOrder.verify(console, times(3)).writeLine("Enter a number");
    inOrder.verify(console).writeLine("YOU WIN!!");
  }

  @Test
  void testInvalidValue(@Mock Game.GameContext context, @Mock Console.Service console, @Mock Random.Service random) throws EOFException {
    when(context.console())
      .thenReturn(console);
    when(context.random())
      .thenReturn(random);
    when(random.nextInt(10)).thenReturn(3);
    when(console.readLine()).thenReturn("y", "c", "?", "3");

    game().eval(context);

    var inOrder = inOrder(console);
    inOrder.verify(console).writeLine("Do you want to play a game? (Y/y)");
    inOrder.verify(console).writeLine("Enter a number");
    inOrder.verify(console).writeLine("Invalid value");
    inOrder.verify(console, times(2)).writeLine("Enter a number");
    inOrder.verify(console).writeLine("YOU WIN!!");
  }

  @Test
  void testQuit(@Mock Game.GameContext context, @Mock Console.Service console) throws EOFException {
    when(context.console())
      .thenReturn(console);
    when(console.readLine()).thenReturn("n");

    game().eval(context);

    var inOrder = inOrder(console);
    inOrder.verify(console).writeLine("Do you want to play a game? (Y/y)");
    inOrder.verify(console).writeLine("Bye!");
  }
}
