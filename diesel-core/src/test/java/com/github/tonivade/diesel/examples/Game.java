/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.examples;

import static com.github.tonivade.diesel.Combine.attempt;
import static com.github.tonivade.diesel.Combine.branch;
import static com.github.tonivade.diesel.Combine.chain;
import static com.github.tonivade.diesel.Combine.local;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Combine.recover;
import static com.github.tonivade.diesel.Console.prompt;
import static com.github.tonivade.diesel.Console.writeLine;
import static com.github.tonivade.diesel.Random.nextInt;

import com.github.tonivade.diesel.Console;
import com.github.tonivade.diesel.Program;
import com.github.tonivade.diesel.Random;
import com.github.tonivade.diesel.Ref;
import com.github.tonivade.diesel.Unit;

/*
 * This is an application example using Combine.local() to get access to specific contexts. This way
 * you don't need a big class that requires to implement all the different context required by
 * each individual mini-program. This way you can mix different context in the same application.
 */
interface Game {

  sealed interface GameError {}

  record NumberFormatError(String input) implements GameError {}

  static void main(String... args) {
    game().eval(new GameContext() {});
  }

  static Program<GameContext, GameError, Unit> game() {
    return pipe(
        Ref.make(0),
        reference -> pipe(
            local(prompt("Do you want to play a game? (Y/y)"), GameContext::console),
            branch(
                answer -> answer.equalsIgnoreCase("y"),
                _ -> pipe(
                    local(randomNumber(reference), GameContext::random),
                    _ -> local(loop(reference), GameContext::console)),
                _ -> local(writeLine("Bye!"), GameContext::console)
                )
            )
        );
  }

  static Program<Random.Service, GameError, Unit> randomNumber(Ref<Integer> reference) {
    return pipe(
        nextInt(10),
        reference::set
      );
  }

  static Program<Console.Service, GameError, Unit> loop(Ref<Integer> reference) {
    return pipe(
        readNumber(),
        n -> checkNumber(reference, n),
        branch(
            () -> writeLine("YOU WIN!!"),
            () -> loop(reference)
          )
      );
  }

  static Program<Console.Service, GameError, Integer> readNumber() {
    return recover(
        pipe(
          prompt("Enter a number"),
          value -> attempt(()  -> Integer.parseInt(value), _ -> new NumberFormatError(value))
        ),
        _ -> pipe(writeLine("Invalid value"), _ -> readNumber())
      );
  }

  static <S, E> Program<S, E, Boolean> checkNumber(Ref<Integer> reference, int number) {
    return chain(
        reference.get(),
        value -> value == number
      );
  }

  abstract class GameContext {

    Console.Service console() {
      return new Console.Service() {};
    }

    Random.Service random() {
      return new Random.Service() {};
    }
  }
}
