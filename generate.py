from pathlib import Path

import jinja2

environment = jinja2.Environment()

finisher_template = environment.from_string("""/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.function;

// generated code
/**
 * A function of {{ value }} values, used to combine the results of {{ value }} programs, resources or
 * results, like in {@code zip} or {@code parZip}.
 *
{% for i in range(value) %} * @param <T{{ i }}> the type of the value in position {{ i }}
{% endfor %} * @param <R> the type of the combined value
 */
@FunctionalInterface
public interface Finisher{{ value }}<{% for i in range(value) %}T{{ i }}, {% endfor %}R> {

  /**
   * Combines the given values.
   *
{% for i in range(value) %}   * @param t{{ i }} the value in position {{ i }}
{% endfor %}   * @return the combined value
   */
  R apply({% for i in range(value) %}T{{ i }} t{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %});

  /**
   * Returns a finisher that keeps the first value and ignores the {% if value == 2 %}other{% else %}others{% endif %}.
   *
{% for i in range(value) %}   * @param <T{{ i }}> the type of the value in position {{ i }}
{% endfor %}   * @return a finisher that returns the first value
   */
  static <{% for i in range(value) %}T{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %}> Finisher{{ value }}<{% for i in range(value) %}T{{ i }}, {% endfor %}T0> first() {
    return (t0{% for i in range(value - 1) %}, _{% endfor %}) -> t0;
  }

  /**
   * Returns a finisher that keeps the last value and ignores the {% if value == 2 %}other{% else %}others{% endif %}.
   *
{% for i in range(value) %}   * @param <T{{ i }}> the type of the value in position {{ i }}
{% endfor %}   * @return a finisher that returns the last value
   */
  static <{% for i in range(value) %}T{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %}> Finisher{{ value }}<{% for i in range(value) %}T{{ i }}, {% endfor %}T{{ value -1 }}> last() {
    return ({% for i in range(value - 1) %}_, {% endfor %}t{{ value - 1}}) -> t{{ value - 1}};
  }
}
""")

result_zip_template = environment.from_string("""
/**
 * Combines the given results using the finisher function if all of them are successful.
 * <p>
 * If any of the results is a failure, the first failure by position is returned.
 *
{% for i in range(value) %} * @param r{{ i }} a result to combine
{% endfor %} * @param finisher the function used to combine the results
 * @param <F> the type of the failure
{% for i in range(value) %} * @param <T{{ i }}> the success type of {@code r{{ i }}}
{% endfor %} * @param <R> the type of the combined result
 * @return a new result with the combined result, or the first failure
 */
static <F, {% for i in range(value) %}T{{ i }}, {% endfor %}R> Result<F, R> zip(
  {% for i in range(value) %} Result<F, T{{ i }}> r{{ i }},
  {% endfor %} Finisher{{ value }}<{% for i in range(value) %}T{{ i }}, {% endfor %}R> finisher) {
  return {% for i in range(value - 1) %}r{{ i }}.flatMap(_{{ i }} ->
    {% endfor %}r{{ value - 1 }}.map(_{{ value - 1 }} -> finisher.apply({% for i in range(value) %}_{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %}))
    {% for i in range(value - 1) %}){% endfor %};
}
""")

program_zip_template = environment.from_string("""
/**
 * Executes the given programs sequentially and combines their results using the finisher function.
 * <p>
 * The execution stops at the first program that fails, and the resulting program fails with
 * that error. The programs after it are not executed.
 *
{% for i in range(value) %} * @param p{{ i }} a program to combine
{% endfor %} * @param finisher the function used to combine the results
 * @param <S> the type of the state
 * @param <E> the type of the error
{% for i in range(value) %} * @param <T{{ i }}> the success type of {@code p{{ i }}}
{% endfor %} * @param <R> the type of the combined result
 * @return a new program with the combined result, or the first failure
 */
public static <S, E, {% for i in range(value) %}T{{ i }}, {% endfor %}R> Program<S, E, R> zip(
{% for i in range(value) %}    Program<S, E, T{{ i }}> p{{ i }},
{% endfor %}    Finisher{{ value }}<{% for i in range(value) %}T{{ i }}, {% endfor %}R> finisher) {
{% if value <= 3 %}  return {% for i in range(value - 1) %}p{{ i }}.flatMap(_{{ i }} -> {% endfor %}p{{ value - 1 }}.map(_{{ value - 1 }} -> finisher.apply({% for i in range(value) %}_{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %})){% for i in range(value - 1) %}){% endfor %};
{% else %}  return p0.flatMap(_0 ->
{% for i in range(1, value - 1) %}      p{{ i }}.flatMap(_{{ i }} ->
{% endfor %}      p{{ value - 1 }}.map(_{{ value - 1 }} -> finisher.apply({% for i in range(value) %}_{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %})){% for i in range(value - 1) %}){% endfor %};
{% endif %}}
""")

program_parzip_template = environment.from_string("""
/**
 * Executes the given programs in parallel using the provided executor and combines their results
 * using the finisher function.
 *
 * <p>
 * The execution is fail-fast: as soon as any program fails, the remaining programs are
 * cancelled and the resulting program fails with that error. If several programs fail, the
 * error returned is the first one to happen in time, not the first by position. Cancelled
 * programs stop at their next step and run their finalizers, and the resulting program
 * completes once they have stopped. Cancellation is cooperative, so code that is already
 * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
 *
{% for i in range(value) %} * @param p{{ i }} a program to be executed in parallel
{% endfor %} * @param finisher the function used to combine the results
 * @param executor the executor used to execute the programs in parallel
 * @param <S> the type of the state
 * @param <E> the type of the error
{% for i in range(value) %} * @param <T{{ i }}> the result type of {@code p{{ i }}}
{% endfor %} * @param <R> the type of the combined result
 * @return a new program representing the parallel computation
 */
public static <S, E, {% for i in range(value) %}T{{ i }}, {% endfor %}R> Program<S, E, R> parZip(
  {% for i in range(value) %} Program<S, E, T{{ i }}> p{{ i }},
  {% endfor %} Finisher{{ value }}<{% for i in range(value) %}T{{ i }}, {% endfor %}R> finisher,
   Executor executor) {
     return zip(
      {% for i in range(value) %} p{{ i }}.fork(executor),
      {% endfor %} ({% for i in range(value) %}f{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %}) ->
        Fiber.<S, E, R>joinAll(
          List.of({% for i in range(value) %}f{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %}),
          () -> Result.zip({% for i in range(value) %}f{{ i }}.resultNow(), {% endfor %}finisher)))
      .flatMap(identity());
}
""")

program_parzip_default_template = environment.from_string("""
/**
 * Executes the given programs in parallel using virtual threads and combines their results
 * using the finisher function.
 *
 * <p>
 * The execution is fail-fast: as soon as any program fails, the remaining programs are
 * cancelled and the resulting program fails with that error. If several programs fail, the
 * error returned is the first one to happen in time, not the first by position. Cancelled
 * programs stop at their next step and run their finalizers, and the resulting program
 * completes once they have stopped. Cancellation is cooperative, so code that is already
 * running, like a blocking call inside {@code supply} or {@code task}, finishes first.
 *
{% for i in range(value) %} * @param p{{ i }} a program to be executed in parallel
{% endfor %} * @param finisher the function used to combine the results
 * @param <S> the type of the state
 * @param <E> the type of the error
{% for i in range(value) %} * @param <T{{ i }}> the result type of {@code p{{ i }}}
{% endfor %} * @param <R> the type of the combined result
 * @return a new program representing the parallel computation
 */
public static <S, E, {% for i in range(value) %}T{{ i }}, {% endfor %}R> Program<S, E, R> parZip(
{% for i in range(value) %}    Program<S, E, T{{ i }}> p{{ i }},
{% endfor %}    Finisher{{ value }}<{% for i in range(value) %}T{{ i }}, {% endfor %}R> finisher) {
  return parZip({% for i in range(value) %}p{{ i }}, {% endfor %}finisher, DEFAULT_EXECUTOR);
}
""")

program_pipe_template = environment.from_string("""
/**
 * Executes the given program and passes its result to the next function, which returns
 * the next program to execute, and so on, returning the result of the last one.
 * <p>
 * Equivalent to chaining {@code flatMap} calls. The execution stops at the first program that
 * fails, and the resulting program fails with that error.
 *
 * @param p0 the program to execute first
{% for i in range(value - 1) %} * @param p{{ i + 1 }} the function that receives the result of the previous step and returns the next program
{% endfor %} * @param <S> the type of the state
 * @param <E> the type of the error
 * @param <T0> the result type of {@code p0}
{% for i in range(value - 1) %} * @param <T{{ i + 1 }}> the result type of step {@code p{{ i + 1 }}}
{% endfor %} * @return a new program with the result of the last step
 */
public static <S, E, {% for i in range(value) %}T{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %}> Program<S, E, T{{ value - 1}}> pipe(
    Program<S, E, T0> p0,
{% for i in range(value - 1) %}    Function<? super T{{ i }}, ? extends Program<S, E, T{{ i + 1 }}>> p{{ i + 1 }}{% if i < value - 2 %},
{% endif %}{% endfor %}) {
  return p0{% for i in range(value - 1) %}.flatMap(p{{ i + 1}}){% endfor %};
}
""")

program_chain_template = environment.from_string("""
/**
 * Executes the given program and transforms its result by applying the given functions
 * in order, each one receiving the result of the previous one.
 * <p>
 * Equivalent to chaining {@code map} calls. If the program fails, the functions are not applied
 * and the resulting program fails with that error.
 *
 * @param p0 the program to execute first
{% for i in range(value - 1) %} * @param p{{ i + 1 }} the function that transforms the result of the previous step
{% endfor %} * @param <S> the type of the state
 * @param <E> the type of the error
 * @param <T0> the result type of {@code p0}
{% for i in range(value - 1) %} * @param <T{{ i + 1 }}> the result type of step {@code p{{ i + 1 }}}
{% endfor %} * @return a new program with the result of the last step
 */
public static <S, E, {% for i in range(value) %}T{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %}> Program<S, E, T{{ value - 1}}> chain(
    Program<S, E, T0> p0,
{% for i in range(value - 1) %}    Function<? super T{{ i }}, ? extends T{{ i + 1 }}> p{{ i + 1 }}{% if i < value - 2 %},
{% endif %}{% endfor %}) {
  return p0{% for i in range(value - 1) %}.map(p{{ i + 1}}){% endfor %};
}
""")

resource_zip_template = environment.from_string("""
/**
 * Acquires the given resources sequentially and combines their values using the finisher function.
 * <p>
 * Each resource is acquired after the previous one, and they are released in reverse order. If an
 * acquisition fails, the resources already acquired are released, the resources after it are not
 * acquired, and the resulting resource fails with that error. If the finisher throws an
 * exception, all of them are released, the last one first, and then the exception goes on.
 *
{% for i in range(value) %} * @param r{{ i }} a resource to combine
{% endfor %} * @param finisher the function used to combine the values
 * @param <S> the type of the state
 * @param <E> the type of the error
{% for i in range(value) %} * @param <T{{ i }}> the type of the value of {@code r{{ i }}}
{% endfor %} * @param <R> the type of the combined value
 * @return a new resource with the combined value
 */
public static <S, E, {% for i in range(value) %}T{{ i }}, {% endfor %}R> Resource<S, E, R> zip(
{% for i in range(value) %}    Resource<S, E, T{{ i }}> r{{ i }},
{% endfor %}    Finisher{{ value }}<{% for i in range(value) %}T{{ i }}, {% endfor %}R> finisher) {
{% if value <= 3 %}  return {% for i in range(value - 1) %}r{{ i }}.flatMap(_{{ i }} -> {% endfor %}r{{ value - 1 }}.map(_{{ value - 1 }} -> finisher.apply({% for i in range(value) %}_{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %})){% for i in range(value - 1) %}){% endfor %};
{% else %}  return r0.flatMap(_0 ->
{% for i in range(1, value - 1) %}      r{{ i }}.flatMap(_{{ i }} ->
{% endfor %}      r{{ value - 1 }}.map(_{{ value - 1 }} -> finisher.apply({% for i in range(value) %}_{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %})){% for i in range(value - 1) %}){% endfor %};
{% endif %}}
""")

resource_parzip_template = environment.from_string("""
/**
 * Acquires the given resources in parallel using the provided executor and combines their values
 * using the finisher function.
 *
 * <p>
 * Each acquisition runs in its own program, and it waits for all of them, even if one fails: an
 * acquisition can't be cancelled, so whatever it acquires must be released. If all of them
 * succeed, they are released in reverse order, the last one first, like with
 * {@link Combine#zip(Resource, Resource, Finisher2)}. If any of them fails, the ones that succeeded
 * are released, with that failure as their {@link Outcome}, and then the failure goes on. If the
 * finisher throws an exception, all of them are released with it as their {@link Outcome}, the
 * last one first, and then the exception goes on.
 *
 * <p>
 * If several fail, an exception goes on rather than an error, because an error can't keep the
 * exception as suppressed and it would be lost: the first exception by position, with the other
 * exceptions added to it as suppressed. If none of them threw, the first error by position goes on.
 *
 * <p>
 * If the program that uses the resource is cancelled during the acquisition, it cancels all the
 * acquisitions, which stop only at the waits they wrap with their {@link Program.Poll}, and it
 * releases whatever they acquired.
 *
{% for i in range(value) %} * @param r{{ i }} a resource to be acquired in parallel
{% endfor %} * @param finisher the function used to combine the values
 * @param executor the executor used to acquire the resources in parallel
 * @param <S> the type of the state
 * @param <E> the type of the error
{% for i in range(value) %} * @param <T{{ i }}> the type of the value of {@code r{{ i }}}
{% endfor %} * @param <R> the type of the combined value
 * @return a new resource with the combined value
 */
public static <S, E, {% for i in range(value) %}T{{ i }}, {% endfor %}R> Resource<S, E, R> parZip(
{% for i in range(value) %}    Resource<S, E, T{{ i }}> r{{ i }},
{% endfor %}    Finisher{{ value }}<{% for i in range(value) %}T{{ i }}, {% endfor %}R> finisher,
    Executor executor) {
  return Resource.eval(zip(
{% for i in range(value) %}      r{{ i }}.forkAcquisition(executor),
{% endfor %}      ({% for i in range(value) %}a{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %}) -> Resource.joinAll(
          List.of({% for i in range(value) %}a{{ i }}{% if i < value - 1 %}, {% endif %}{% endfor %}),
          () -> finisher.apply({% for i in range(value) %}a{{ i }}.value(){% if i < value - 1 %}, {% endif %}{% endfor %}))))
    .flatMap(identity());
}
""")

resource_parzip_default_template = environment.from_string("""
/**
 * Acquires the given resources in parallel using virtual threads and combines their values using
 * the finisher function, see {@link #parZip({% for i in range(value) %}Resource, {% endfor %}Finisher{{ value }}, Executor)}.
 *
{% for i in range(value) %} * @param r{{ i }} a resource to be acquired in parallel
{% endfor %} * @param finisher the function used to combine the values
 * @param <S> the type of the state
 * @param <E> the type of the error
{% for i in range(value) %} * @param <T{{ i }}> the type of the value of {@code r{{ i }}}
{% endfor %} * @param <R> the type of the combined value
 * @return a new resource with the combined value
 */
public static <S, E, {% for i in range(value) %}T{{ i }}, {% endfor %}R> Resource<S, E, R> parZip(
{% for i in range(value) %}    Resource<S, E, T{{ i }}> r{{ i }},
{% endfor %}    Finisher{{ value }}<{% for i in range(value) %}T{{ i }}, {% endfor %}R> finisher) {
  return parZip({% for i in range(value) %}r{{ i }}, {% endfor %}finisher, DEFAULT_EXECUTOR);
}
""")

# relative to this script, so it can run from any directory
SOURCES = Path(__file__).resolve().parent / "diesel-core/src/main/java/com/github/tonivade/diesel"

# UTF-8 and \n line endings, whatever the defaults of the system: the sources have non-ASCII
# characters, like the copyright headers
def read(path):
  with open(path, encoding="utf-8") as file:
    return file.read()

def write(path, text):
  with open(path, "w", encoding="utf-8", newline="\n") as file:
    file.write(text)

for i in range(2, 10):
  write(SOURCES / f"function/Finisher{i}.java", finisher_template.render(value=i) + "\n")

# each section is filled in its file, between the BEGIN and END markers, with each template for
# every arity, from 2 to 9: several templates in a section are interleaved, arity by arity
SECTIONS = [
  ("Result.java", "zip", [result_zip_template]),
  ("Combine.java", "pipe", [program_pipe_template]),
  ("Combine.java", "chain", [program_chain_template]),
  ("Combine.java", "zip", [program_zip_template]),
  ("Combine.java", "zip resources", [resource_zip_template]),
  ("Concurrent.java", "parZip", [program_parzip_template]),
  ("Concurrent.java", "parZip default executor", [program_parzip_default_template]),
  ("Concurrent.java", "parZip resources", [resource_parzip_template, resource_parzip_default_template]),
]

def indent(text):
  return "\n".join("  " + line if line else line for line in text.split("\n"))

def render(templates):
  return "\n\n".join(indent(template.render(value=i).strip("\n")) for i in range(2, 10) for template in templates)

def fill(path, name, content):
  source = read(path)
  begin = f"  // BEGIN GENERATED {name} (generate.py, do not edit)\n"
  end = f"  // END GENERATED {name}\n"
  if source.count(begin) != 1 or source.count(end) != 1:
    raise SystemExit(f"{path}: expected one pair of markers for {name}")
  start = source.index(begin) + len(begin)
  finish = source.index(end)
  if finish < start:
    raise SystemExit(f"{path}: the markers of {name} are in the wrong order")
  write(path, source[:start] + content + "\n" + source[finish:])

for file, name, templates in SECTIONS:
  fill(SOURCES / file, name, render(templates))
