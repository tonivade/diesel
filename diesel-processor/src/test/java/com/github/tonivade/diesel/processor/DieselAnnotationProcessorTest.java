/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.processor;

import static com.google.common.truth.Truth.assert_;
import static com.google.testing.compile.JavaFileObjects.forSourceLines;
import static com.google.testing.compile.JavaSourceSubjectFactory.javaSource;
import static com.google.testing.compile.JavaSourcesSubjectFactory.javaSources;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.JavaFileObject.Kind;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DieselAnnotationProcessorTest {

  @Test
  void shouldGenerateDslCode() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public interface Console {
        String readLine();
        void writeLine(String line);
      }""");

    var expected = forSourceLines("test.ConsoleApi",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Unit;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, String> readLine() {
          return Program.access(state -> state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, Unit> writeLine(String line) {
          return Program.inspect(state -> state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWhenThrows() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public interface Console {
        String readLine() throws Exception;
        void writeLine(String line);
      }""");

    var expected = forSourceLines("test.ConsoleApi",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Result;
      import com.github.tonivade.diesel.Unit;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import java.lang.Throwable;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console> Program<S, Throwable, String> readLine() {
          return Program.accessResult(state -> Result.attempt(() -> state.readLine()));
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, Unit> writeLine(String line) {
          return Program.inspect(state -> state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWhenAVoidMethodThrows() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import java.io.IOException;

      @Diesel
      public interface Console {
        void writeLine(String line) throws IOException;
      }""");

    var expected = forSourceLines("test.ConsoleApi",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Result;
      import com.github.tonivade.diesel.Unit;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import java.lang.Throwable;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console> Program<S, Throwable, Unit> writeLine(String line) {
          return Program.accessResult(state -> Result.attempt(() -> { state.writeLine(line); return Unit.unit(); }));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeInheritanceWithThrows() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;

      interface Parent<E extends Exception> {
        Result<Void, String> read() throws E;
      }

      @Diesel
      public interface Console extends Parent<RuntimeException> {
      }""");

    var expected = forSourceLines("test.ConsoleDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Result;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({
            "unchecked",
            "rawtypes"
        })
        static <S extends Console, E> Program<S, E, String> read() {
          return Program.accessResult(state -> (Result) state.read());
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldFailWhenAMethodReturningAResultDeclaresCheckedExceptions() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;
      import java.io.IOException;

      @Diesel
      public interface Console {
        Result<String, String> readLine() throws IOException;
      }""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .failsToCompile()
        .withErrorContaining("method readLine returns a Result or a CompletableFuture, so it can't declare checked exceptions");
  }

  @Test
  void shouldAcceptUncheckedExceptionsInAMethodReturningAResult() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;

      @Diesel
      public interface Console {
        Result<String, String> readLine() throws IllegalStateException;
      }""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .compilesWithoutError();
  }

  @Test
  void shouldGenerateDslCodeWithInheritedInterfaces() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      interface Reader {
        String readLine();
      }

      @Diesel
      public interface Console extends Reader {
        void writeLine(String line);
      }""");

    var expected = forSourceLines("test.ConsoleApi",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Unit;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, String> readLine() {
          return Program.access(state -> state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, Unit> writeLine(String line) {
          return Program.inspect(state -> state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithVarArgs() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public interface Console {
        String readLine();
        void writeLine(String line, Object...params);
      }""");

    var expected = forSourceLines("test.ConsoleApi",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Unit;
      import java.lang.Object;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, String> readLine() {
          return Program.access(state -> state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, Unit> writeLine(String line, Object... params) {
          return Program.inspect(state -> state.writeLine(line, params));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldIgnorePrivateAndStaticMethods() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public interface Console {
        String readLine();
        void writeLine(String line);

        static void hello() {
        }

        private void bye() {
        }
      }""");

    var expected = forSourceLines("test.ConsoleApi",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Unit;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, String> readLine() {
          return Program.access(state -> state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, Unit> writeLine(String line) {
          return Program.inspect(state -> state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldIgnoreEmptyDslName() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel("")
      public interface Console {
        String readLine();
        void writeLine(String line);
      }""");

    var expected = forSourceLines("test.ConsoleDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Unit;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, String> readLine() {
          return Program.access(state -> state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, Unit> writeLine(String line) {
          return Program.inspect(state -> state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldIgnoreBlankDslName() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel("    ")
      public interface Console {
        String readLine();
        void writeLine(String line);
      }""");

    var expected = forSourceLines("test.ConsoleDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Unit;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, String> readLine() {
          return Program.access(state -> state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, Unit> writeLine(String line) {
          return Program.inspect(state -> state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithCustomName() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel("ConsoleApi")
      public interface Console {
        String readLine();
        void writeLine(String line);
      }""");

    var expected = forSourceLines("test.ConsoleDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Unit;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleApi {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, String> readLine() {
          return Program.access(state -> state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E> Program<S, E, Unit> writeLine(String line) {
          return Program.inspect(state -> state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithPrimitiveTypes() {
    var file = forSourceLines("test.State",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public interface State {
        int get();
        void set(int value);
      }""");

    var expected = forSourceLines("test.StateDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Unit;
      import java.lang.Integer;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface StateDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends State, E> Program<S, E, Integer> get() {
          return Program.access(state -> state.get());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends State, E> Program<S, E, Unit> set(int value) {
          return Program.inspect(state -> state.set(value));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithCustomErrorType() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel(errorType = String.class)
      public interface Console {
        String readLine();
        void writeLine(String line);
      }""");

    var expected = forSourceLines("test.ConsoleDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Unit;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E extends String> Program<S, E, String> readLine() {
          return Program.access(state -> state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E extends String> Program<S, E, Unit> writeLine(String line) {
          return Program.inspect(state -> state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithResult() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;
      import com.github.tonivade.diesel.Unit;

      @Diesel(errorType = Exception.class)
      public interface Console {
        Result<Exception, String> readLine();
        Result<Exception, Unit> writeLine(String line);
      }""");

    var expected = forSourceLines("test.ConsoleDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Result;
      import com.github.tonivade.diesel.Unit;
      import java.lang.Exception;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E extends Exception> Program<S, E, String> readLine() {
          return Program.accessResult(state -> (Result) state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E extends Exception> Program<S, E, Unit> writeLine(String line) {
          return Program.accessResult(state -> (Result) state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldFailWithVoid() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;

      @Diesel(errorType = Exception.class)
      public interface Console {
        Result<Exception, String> readLine();
        Void writeLine(String line);
      }""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .failsToCompile()
        .withErrorContaining("the return type of method writeLine is not valid: cannot be Void, use Unit");
  }

  @Test
  void shouldFailWithResultVoid() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;

      @Diesel(errorType = Exception.class)
      public interface Console {
        Result<Exception, String> readLine();
        Result<Exception, Void> writeLine(String line);
      }""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .failsToCompile()
        .withErrorContaining("the return type of method writeLine is not valid: cannot be Void, use Unit");
  }

  @Test
  void shouldFailWithFutureVoid() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import java.util.concurrent.CompletableFuture;

      @Diesel(errorType = Exception.class)
      public interface Console {
        CompletableFuture<String> readLine();
        CompletableFuture<Void> writeLine(String line);
      }""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .failsToCompile()
        .withErrorContaining("the return type of method writeLine is not valid: cannot be Void, use Unit");
  }

  @Test
  void shouldFailWithFutureResultVoid() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;
      import java.util.concurrent.CompletableFuture;

      @Diesel(errorType = Exception.class)
      public interface Console {
        CompletableFuture<String> readLine();
        CompletableFuture<Result<Exception, Void>> writeLine(String line);
      }""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .failsToCompile()
        .withErrorContaining("the return type of method writeLine is not valid: cannot be Void, use Unit");
  }

  @Test
  void shouldGenerateDslCodeWithResultWildcard() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;
      import com.github.tonivade.diesel.Unit;

      @Diesel(errorType = Exception.class)
      public interface Console {
        Result<Exception, ? extends String> readLine();
        Result<Exception, ? extends Unit> writeLine(String line);
      }""");

    var expected = forSourceLines("test.ConsoleDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Result;
      import com.github.tonivade.diesel.Unit;
      import java.lang.Exception;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E extends Exception> Program<S, E, ? extends String> readLine() {
          return Program.accessResult(state -> (Result) state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E extends Exception> Program<S, E, ? extends Unit> writeLine(String line) {
          return Program.accessResult(state -> (Result) state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithRawResult() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;

      @Diesel(errorType = Exception.class)
      public interface Console {
        Result readLine();
        Result writeLine(String line);
      }""");

    var expected = forSourceLines("test.ConsoleDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Result;
      import java.lang.Exception;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E extends Exception> Program<S, E, ?> readLine() {
          return Program.accessResult(state -> (Result) state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E extends Exception> Program<S, E, ?> writeLine(String line) {
          return Program.accessResult(state -> (Result) state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithRawCompletableFuture() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import java.util.concurrent.CompletableFuture;

      @Diesel(errorType = Exception.class)
      public interface Console {
        CompletableFuture readLine();
        CompletableFuture writeLine(String line);
      }""");

    var expected = forSourceLines("test.ConsoleDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import java.lang.Exception;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E extends Exception> Program<S, E, ?> readLine() {
          return Program.accessFuture(state -> state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E extends Exception> Program<S, E, ?> writeLine(String line) {
          return Program.accessFuture(state -> state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeRawCompletableFutureResult() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;
      import java.util.concurrent.CompletableFuture;

      @Diesel(errorType = Exception.class)
      public interface Console {
        CompletableFuture<Result> readLine();
        CompletableFuture<Result> writeLine(String line);
      }""");

    var expected = forSourceLines("test.ConsoleDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import java.lang.Exception;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import java.util.concurrent.CompletableFuture;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface ConsoleDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E extends Exception> Program<S, E, ?> readLine() {
          return Program.accessFutureResult(state -> (CompletableFuture) state.readLine());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Console, E extends Exception> Program<S, E, ?> writeLine(String line) {
          return Program.accessFutureResult(state -> (CompletableFuture) state.writeLine(line));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithCompletableFuture() {
    var file = forSourceLines("test.Http",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import java.util.concurrent.CompletableFuture;

      @Diesel
      public interface Http {
        CompletableFuture<String> get(String request);
      }""");

    var expected = forSourceLines("test.HttpDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface HttpDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Http, E> Program<S, E, String> get(String request) {
          return Program.accessFuture(state -> state.get(request));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithCompletableFutureWildcard() {
    var file = forSourceLines("test.Http",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import java.util.concurrent.CompletableFuture;

      @Diesel
      public interface Http {
        CompletableFuture<?> get(String request);
      }""");

    var expected = forSourceLines("test.HttpDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface HttpDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Http, E> Program<S, E, ?> get(String request) {
          return Program.accessFuture(state -> state.get(request));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithCompletableFutureExtendsWildcard() {
    var file = forSourceLines("test.Http",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import java.util.concurrent.CompletableFuture;

      @Diesel
      public interface Http {
        CompletableFuture<? extends String> get(String request);
      }""");

    var expected = forSourceLines("test.HttpDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface HttpDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Http, E> Program<S, E, ? extends String> get(String request) {
          return Program.accessFuture(state -> state.get(request));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithCompletableFutureSuperWildcard() {
    var file = forSourceLines("test.Http",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import java.util.concurrent.CompletableFuture;

      @Diesel
      public interface Http {
        CompletableFuture<? super String> get(String request);
      }""");

    var expected = forSourceLines("test.HttpDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface HttpDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Http, E> Program<S, E, ? super String> get(String request) {
          return Program.accessFuture(state -> state.get(request));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithCompletableFutureAndResult() {
    var file = forSourceLines("test.Http",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;
      import java.util.concurrent.CompletableFuture;

      @Diesel(errorType = String.class)
      public interface Http {
        <T> CompletableFuture<Result<String, T>> get(String request, Class<T> clazz);
      }""");

    var expected = forSourceLines("test.HttpDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import java.lang.Class;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import java.util.concurrent.CompletableFuture;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface HttpDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Http, E extends String, T> Program<S, E, T> get(String request, Class<T> clazz) {
          return Program.accessFutureResult(state -> (CompletableFuture) state.get(request, clazz));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithCompletableFutureAndResultWithExtendsWildcard() {
    var file = forSourceLines("test.Http",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;
      import java.util.concurrent.CompletableFuture;

      @Diesel(errorType = String.class)
      public interface Http {
        <T> CompletableFuture<? extends Result<String, T>> get(String request, Class<T> clazz);
      }""");

    var expected = forSourceLines("test.HttpDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import java.lang.Class;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import java.util.concurrent.CompletableFuture;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface HttpDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Http, E extends String, T> Program<S, E, T> get(String request, Class<T> clazz) {
          return Program.accessFutureResult(state -> (CompletableFuture) state.get(request, clazz));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithCompletableFutureAndRawResultWithWildcard() {
    var file = forSourceLines("test.Http",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;
      import java.util.concurrent.CompletableFuture;

      @Diesel(errorType = String.class)
      public interface Http {
        CompletableFuture<? extends Result> get(String request);
      }""");

    var expected = forSourceLines("test.HttpDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import java.util.concurrent.CompletableFuture;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface HttpDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Http, E extends String> Program<S, E, ?> get(String request) {
          return Program.accessFutureResult(state -> (CompletableFuture) state.get(request));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithGenericMethod() {
    var file = forSourceLines("test.Store",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public interface Store {
        <T> T get(String key, Class<T> type);
        <T> void put(String key, T value);
      }""");

    var expected = forSourceLines("test.StoreDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Unit;
      import java.lang.Class;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface StoreDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Store, E, T> Program<S, E, T> get(String key, Class<T> type) {
          return Program.access(state -> state.get(key,type));
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Store, E, T> Program<S, E, Unit> put(String key, T value) {
          return Program.inspect(state -> state.put(key,value));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithGenericClass() {
    var file = forSourceLines("test.Store",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public interface Store<T> {
        T get(String key);
        void put(String key, T value);
      }""");

    var expected = forSourceLines("test.StoreDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Unit;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface StoreDsl<T> {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <T, S extends Store<T>, E> Program<S, E, T> get(String key) {
          return Program.access(state -> state.get(key));
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <T, S extends Store<T>, E> Program<S, E, Unit> put(String key, T value) {
          return Program.inspect(state -> state.put(key,value));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeExtendsGenericClass() {
    var file = forSourceLines("test.StringStore",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      interface Store<T> {
        T get(String key);
        void put(String key, T value);
      }

      @Diesel
      interface StringStore extends Store<String> {
      }""");

    var expected = forSourceLines("test.StringStoreDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Unit;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface StringStoreDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends StringStore, E> Program<S, E, String> get(String key) {
          return Program.access(state -> state.get(key));
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends StringStore, E> Program<S, E, Unit> put(String key, String value) {
          return Program.inspect(state -> state.put(key,value));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithBoundedGenericMethod() {
    var file = forSourceLines("test.Store",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public interface Store {
        <T extends Number> T get(String key);
        <K, V extends Comparable<V>> V lookup(K key);
      }""");

    var expected = forSourceLines("test.StoreDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import java.lang.Comparable;
      import java.lang.Number;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface StoreDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Store, E, T extends Number> Program<S, E, T> get(String key) {
          return Program.access(state -> state.get(key));
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Store, E, K, V extends Comparable<V>> Program<S, E, V> lookup(K key) {
          return Program.access(state -> state.lookup(key));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldGenerateDslCodeWithGenericMethodReturningResult() {
    var file = forSourceLines("test.Store",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;

      @Diesel(errorType = Exception.class)
      public interface Store {
        <T> Result<Exception, T> get(String key, Class<T> type);
      }""");

    var expected = forSourceLines("test.StoreDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Result;
      import java.lang.Class;
      import java.lang.Exception;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface StoreDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Store, E extends Exception, T> Program<S, E, T> get(String key, Class<T> type) {
          return Program.accessResult(state -> (Result) state.get(key,type));
        }
      }""");

    assert_().about(javaSource())
      .that(file)
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void genericMethodWithClashingTypeVariableInInterface() {
    var file = forSourceLines("test.Store",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public interface Store<S> {
        S get(String key);
      }""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .failsToCompile()
        .withErrorContaining("type variables of Store clash with the type variables generated by @Diesel");
  }

  @Test
  void genericMethodWithClashingTypeVariableInMethod() {
    var file = forSourceLines("test.Store",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public interface Store {
        <E> E get(String key, Class<E> type);
      }""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .failsToCompile()
        .withErrorContaining("clash with the type variables generated by @Diesel");
  }

  @Test
  void genericMethodHidingATypeVariableOfTheInterface() {
    var file = forSourceLines("test.Store",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public interface Store<T> {
        <T> T find(String id);
      }""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .failsToCompile()
        .withErrorContaining("type variables in method find hide the type variables of Store");
  }

  @Test
  void annotationNotSupportedInClasses() {
    var file = forSourceLines("test.User",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public class User {}""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .failsToCompile()
        .withErrorContaining("not supported");
  }

  @Test
  void annotationNotSupportedInRecords() {
    var file = forSourceLines("test.User",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;

      @Diesel
      public record User() {}""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .failsToCompile()
        .withErrorContaining("not supported");
  }

  @Test
  void shouldFailWhenTheErrorOfAResultIsNotTheErrorType() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;
      import java.util.concurrent.CompletableFuture;

      @Diesel(errorType = Exception.class)
      public interface Console {
        Result<String, String> readLine();
        CompletableFuture<? extends Result<? extends String, String>> readLineAsync();
      }""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .failsToCompile()
        .withErrorContaining("the error type of method readLine is not assignable")
        .and()
        .withErrorContaining("the error type of method readLineAsync is not assignable");
  }

  @Test
  void shouldAcceptAnyErrorWithoutErrorType() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;
      import java.util.concurrent.CompletableFuture;

      @Diesel
      public interface Console {
        Result<String, String> readLine();
        CompletableFuture<Result<Integer, String>> readLineAsync();
      }""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .compilesWithoutError();
  }

  @Test
  void shouldGenerateDslCodeWithSubtypes() {
    var future = forSourceLines("test.StringFuture",
      """
      package test;

      import java.util.concurrent.CompletableFuture;

      public class StringFuture extends CompletableFuture<String> {}""");

    var file = forSourceLines("test.Http",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;
      import java.util.concurrent.CompletableFuture;

      @Diesel(errorType = String.class)
      public interface Http {
        Result.Success<String, Integer> success();
        CompletableFuture<Result.Failure<String, Integer>> failure();
        StringFuture text();
      }""");

    var expected = forSourceLines("test.HttpDsl",
      """
      package test;

      import com.github.tonivade.diesel.Program;
      import com.github.tonivade.diesel.Result;
      import java.lang.Integer;
      import java.lang.String;
      import java.lang.SuppressWarnings;
      import java.util.concurrent.CompletableFuture;
      import javax.annotation.processing.Generated;

      @Generated("com.github.tonivade.diesel.processor.DieselAnnotationProcessor")
      public interface HttpDsl {
        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Http, E extends String> Program<S, E, Integer> success() {
          return Program.accessResult(state -> (Result) state.success());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Http, E extends String> Program<S, E, Integer> failure() {
          return Program.accessFutureResult(state -> (CompletableFuture) state.failure());
        }

        @SuppressWarnings({ "unchecked", "rawtypes" } )
        static <S extends Http, E extends String> Program<S, E, String> text() {
          return Program.accessFuture(state -> state.text());
        }
      }""");

    assert_().about(javaSources())
      .that(List.of(future, file))
      .processedWith(new DieselAnnotationProcessor())
      .compilesWithoutError()
      .and()
      .generatesSources(expected);
  }

  @Test
  void shouldFailWhenTheErrorOfAResultSubtypeIsNotTheErrorType() {
    var file = forSourceLines("test.Console",
      """
      package test;

      import com.github.tonivade.diesel.Diesel;
      import com.github.tonivade.diesel.Result;

      @Diesel(errorType = Exception.class)
      public interface Console {
        Result.Success<String, String> readLine();
      }""");

    assert_().about(javaSource()).that(file)
        .processedWith(new DieselAnnotationProcessor())
        .failsToCompile()
        .withErrorContaining("the error type of method readLine is not assignable");
  }

  @Test
  void shouldBeDeclaredAsIsolatingForGradle() throws IOException {
    try (var resource = DieselAnnotationProcessor.class.getResourceAsStream(
        "/META-INF/gradle/incremental.annotation.processors")) {
      assertThat(resource).isNotNull();
      assertThat(new String(resource.readAllBytes(), UTF_8).strip())
          .isEqualTo(DieselAnnotationProcessor.class.getName() + ",isolating");
    }
  }

  @Test
  void shouldLinkEachGeneratedFileToItsInterface(@TempDir Path output) throws IOException {
    // an isolating processor must give exactly one originating element for each file
    var console = forSourceLines("test.Console",
      """
      package test;

      @com.github.tonivade.diesel.Diesel
      public interface Console {
        String readLine();
      }""");
    var store = forSourceLines("test.Store",
      """
      package test;

      @com.github.tonivade.diesel.Diesel
      public interface Store {
        String load();
      }""");

    var compiler = ToolProvider.getSystemJavaCompiler();
    var origins = new HashMap<String, List<String>>();
    try (var files = collectFiles(compiler, origins)) {
      var task = compiler.getTask(null, files, null, List.of("-d", output.toString()), null, List.of(console, store));
      task.setProcessors(List.of(new DieselAnnotationProcessor()));
      assertThat(task.call()).isTrue();
    }
    assertThat(origins).isEqualTo(Map.of(
        "test.ConsoleDsl", List.of(console.getName()),
        "test.StoreDsl", List.of(store.getName())));
  }

  private ForwardingJavaFileManager<JavaFileManager> collectFiles(JavaCompiler compiler, HashMap<String, List<String>> origins) {
    return new ForwardingJavaFileManager<JavaFileManager>(
        compiler.getStandardFileManager(null, null, null)) {
      @Override
      public JavaFileObject getJavaFileForOutputForOriginatingFiles(
          Location location, String className, Kind kind, FileObject... originatingFiles) throws IOException {
        if (kind == Kind.SOURCE) {
          origins.put(className, Stream.of(originatingFiles).map(FileObject::getName).toList());
        }
        return super.getJavaFileForOutputForOriginatingFiles(location, className, kind, originatingFiles);
      }
    };
  }
}
