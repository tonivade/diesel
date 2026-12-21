///usr/bin/env jbang "$0" "$@" ; exit $?
//DEPS com.github.tonivade:diesel:0.18-SNAPSHOT

/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package examples;

import static com.github.tonivade.diesel.Combine.attempt;
import static com.github.tonivade.diesel.Combine.branch;
import static com.github.tonivade.diesel.Combine.chain;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Combine.recover;
import static com.github.tonivade.diesel.Combine.zip;
import static com.github.tonivade.diesel.Console.prompt;
import static com.github.tonivade.diesel.Console.writeLine;
import static com.github.tonivade.diesel.Program.inspect;
import static com.github.tonivade.diesel.Random.nextInt;

import com.github.tonivade.diesel.Console;
import com.github.tonivade.diesel.Program;
import com.github.tonivade.diesel.Random;
import com.github.tonivade.diesel.Ref;
import com.github.tonivade.diesel.Resource;
import com.github.tonivade.diesel.Unit;

import java.io.EOFException;

public final class Game {

  private Game() {}

  // ---------------------------------------------------------------------------
  // Configuration
  // ---------------------------------------------------------------------------

  record Config(String repositoryName) {}

  // ---------------------------------------------------------------------------
  // Services
  // ---------------------------------------------------------------------------

  interface GameRepository extends AutoCloseable {

    void save(int number);

    @Override
    void close();
  }

  record GameContext(
      Console.Service console,
      Random.Service random,
      GameRepository repository
  ) implements Console.Service, Random.Service {

    @Override
    public void writeLine(String line) {
      console.writeLine(line);
    }

    @Override
    public String readLine() throws EOFException {
      return console.readLine();
    }

    @Override
    public int nextInt(int bound) {
      return random.nextInt(bound);
    }
  }

  // ---------------------------------------------------------------------------
  // Errors
  // ---------------------------------------------------------------------------

  sealed interface GameError {}

  record NumberFormatError(String input) implements GameError {}

  // ---------------------------------------------------------------------------
  // Hints
  // ---------------------------------------------------------------------------

  enum Hint {
    GREATER, LOWER, CORRECT;

    // where the secret number is, compared with the guess
    static Hint of(int secret, int guess) {
      if (secret > guess) {
        return GREATER;
      }
      if (secret < guess) {
        return LOWER;
      }
      return CORRECT;
    }
  }

  // ---------------------------------------------------------------------------
  // Resources
  // ---------------------------------------------------------------------------

  static Resource<Config, GameError, Console.Service> consoleResource() {
    return Resource.of(new Console.Service() {});
  }

  static Resource<Config, GameError, Random.Service> randomResource() {
    return Resource.of(new Random.Service() {});
  }

  static Resource<Config, GameError, GameRepository> repositoryResource() {
    return Resource.from(Game::openRepository);
  }

  static GameRepository openRepository(Config config) {
    IO.println("Opening repository: " + config.repositoryName());
    return new InMemoryGameRepository();
  }

  static Resource<Config, GameError, GameContext> gameContext() {
    return zip(
        consoleResource(),
        randomResource(),
        repositoryResource(),
        GameContext::new);
  }

  // ---------------------------------------------------------------------------
  // Application
  // ---------------------------------------------------------------------------

  static Program<GameContext, GameError, Unit> game() {
    return pipe(
        Ref.make(0),
        reference -> pipe(
            prompt("Do you want to play a game? (Y/y)"),
            branch(
                answer -> answer.equalsIgnoreCase("y"),
                _ -> pipe(
                    randomNumber(reference),
                    _ -> loop(reference)
                ),
                _ -> writeLine("Bye!")
            )
        )
    );
  }

  static Program<GameContext, GameError, Unit> randomNumber(Ref<Integer> reference) {
    return pipe(
        nextInt(100),
        reference::set
    );
  }

  static Program<GameContext, GameError, Unit> loop(Ref<Integer> reference) {
    return pipe(
        readNumber(),
        number -> pipe(
            checkNumber(reference, number),
            hint -> switch (hint) {
              case CORRECT -> pipe(
                  writeLine("YOU WIN!!"),
                  _ -> saveResult(reference)
              );
              case GREATER -> pipe(
                  writeLine("The number is greater than " + number),
                  _ -> loop(reference)
              );
              case LOWER -> pipe(
                  writeLine("The number is lower than " + number),
                  _ -> loop(reference)
              );
            }
        )
    );
  }

  static Program<GameContext, GameError, Unit> saveResult(Ref<Integer> reference) {
    return pipe(
        reference.get(),
        number -> inspect(context -> context.repository().save(number))
    );
  }

  static Program<GameContext, GameError, Integer> readNumber() {
    return recover(
        pipe(
            prompt("Enter a number between 0 and 99"),
            value -> attempt(
                () -> Integer.parseInt(value),
                _ -> new NumberFormatError(value)
            )
        ),
        _ -> pipe(
            writeLine("Invalid value"),
            _ -> readNumber()
        )
    );
  }

  static Program<GameContext, GameError, Hint> checkNumber(Ref<Integer> reference, int number) {
    return chain(
        reference.get(),
        value -> Hint.of(value, number)
    );
  }

  // ---------------------------------------------------------------------------
  // Resource-backed application
  // ---------------------------------------------------------------------------

  static Program<Config, GameError, Unit> application() {
    return gameContext().use(context -> game().provide(context));
  }

  public static void main(String... args) {
    var config = new Config("game-repository");
    application().eval(config);
  }

  // ---------------------------------------------------------------------------
  // Example repository implementation
  // ---------------------------------------------------------------------------

  static final class InMemoryGameRepository implements GameRepository {

    private boolean closed;

    @Override
    public void save(int number) {
      if (closed) {
        throw new IllegalStateException("Repository is closed");
      }
      IO.println("Saving game result: " + number);
    }

    @Override
    public void close() {
      closed = true;
      IO.println("Closing repository");
    }
  }
}
