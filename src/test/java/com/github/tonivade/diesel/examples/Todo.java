/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.examples;

import static com.github.tonivade.diesel.Combine.attempt;
import static com.github.tonivade.diesel.Combine.branch;
import static com.github.tonivade.diesel.Combine.chainAll;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Combine.recover;
import static com.github.tonivade.diesel.Combine.zip;
import static com.github.tonivade.diesel.Console.prompt;
import static com.github.tonivade.diesel.Console.writeLine;
import static com.github.tonivade.diesel.Program.access;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.inspect;
import static com.github.tonivade.diesel.Program.succeed;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.examples.Todo.State.COMPLETED;
import static com.github.tonivade.diesel.examples.Todo.State.NOT_COMPLETED;
import static java.util.stream.Collectors.joining;

import com.github.tonivade.diesel.Console;
import com.github.tonivade.diesel.Program;
import com.github.tonivade.diesel.Ref;
import com.github.tonivade.diesel.Unit;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

interface Todo {

  sealed interface TodoError {}

  record NumberFormatError(String input) implements TodoError {}
  record InvalidOption(int action) implements TodoError {}

  interface Repository {
    void create(TodoEntity todo);
    void update(int id, UnaryOperator<TodoEntity> update);
    Optional<TodoEntity> find(int id);
    List<TodoEntity> findAll();
    void delete(int id);
    void deleteAll();
  }

  enum State {
    NOT_COMPLETED, COMPLETED
  }

  record TodoEntity(int id, String title, State state) {
    TodoEntity withState(State state) {
      return new TodoEntity(id, title, state);
    }
  }

  static void main(String... args) {
    program().eval(new TodoContext() {});
  }

  static Program<TodoContext, TodoError, Unit> program() {
    return pipe(Ref.make(0), Todo::loop);
  }

  static Program<TodoContext, TodoError, Unit> loop(Ref<Integer> reference) {
    return pipe(
        printMenuAndGetOption(),
        branch(
            Todo::isExit,
            _ -> writeLine("Bye!"),
            action ->
                pipe(
                    recover(
                        executeAction(reference, action),
                        error -> writeLine("error: " + error)),
                    _ -> loop(reference)))
        );
  }

  static boolean isExit(Integer action) {
    return action == 7;
  }

  static Program<TodoContext, TodoError, Integer> printMenuAndGetOption() {
    return recover(
        pipe(
          printMenu(),
          _ -> readOption()
        ),
        error -> pipe(
            writeLine("error: " + error),
            _ -> printMenuAndGetOption())
      );
  }

  static Program<TodoContext, TodoError, Unit> executeAction(Ref<Integer> reference, int action) {
    return switch (action) {
      case 1 -> createTodo(reference);
      case 2 -> findAllTodos();
      case 3 -> findTodo();
      case 4 -> deleteTodo();
      case 5 -> deleteAllTodos();
      case 6 -> markCompleted();
      default -> failure(new InvalidOption(action));
    };
  }

  static Program<TodoContext, TodoError, Integer> readOption() {
    return pipe(
        prompt("Select an option:"),
        Todo::parseInt
      );
  }

  static Program<TodoContext, TodoError, Unit> printMenu() {
    return chainAll(
        writeLine("Menu"),
        writeLine("1. Create"),
        writeLine("2. List"),
        writeLine("3. Find"),
        writeLine("4. Delete"),
        writeLine("5. Clear"),
        writeLine("6. Completed"),
        writeLine("7. Exit")
      );
  }

  static <S extends Repository, E extends TodoError> Program<S, E, Unit> create(TodoEntity todo) {
    return inspect(repository -> repository.create(todo));
  }

  static <S extends Repository, E extends TodoError> Program<S, E, Unit> update(int id, UnaryOperator<TodoEntity> update) {
    return inspect(repository -> repository.update(id, update));
  }

  static <S extends Repository, E extends TodoError> Program<S, E, Optional<TodoEntity>> findOne(int id) {
    return access(repository -> repository.find(id));
  }

  static <S extends Repository, E extends TodoError> Program<S, E, List<TodoEntity>> findAll() {
    return access(Repository::findAll);
  }

  static <S extends Repository, E extends TodoError> Program<S, E, Unit> deleteOne(int id) {
    return inspect(repository -> repository.delete(id));
  }

  static <S extends Repository, E extends TodoError> Program<S, E, Unit> deleteAll() {
    return inspect(repository -> repository.deleteAll());
  }

  static Program<TodoContext, TodoError, Unit> findAllTodos() {
    return pipe(
        findAll(),
        succeed(list -> list.stream().map(Object::toString).collect(joining("\n"))),
        Console::writeLine
      );
  }

  static Program<TodoContext, TodoError, Unit> deleteAllTodos() {
    return pipe(
        deleteAll(),
        _ -> writeLine("all todo removed"));
  }

  static Program<TodoContext, TodoError, Unit> createTodo(Ref<Integer> reference) {
    return pipe(
        zip(
            reference.updateAndGet(x -> x + 1),
            prompt("Enter title"),
            (id, title) -> new TodoEntity(id, title, NOT_COMPLETED)),
        Todo::create,
        _ -> writeLine("todo created"));
  }

  static Program<TodoContext, TodoError, Unit> deleteTodo() {
    return pipe(
        promptId(),
        Todo::deleteOne,
        _ -> writeLine("todo removed"));
  }

  static Program<TodoContext, TodoError, Unit> findTodo() {
    return pipe(
        promptId(),
        Todo::findOne,
        optional -> success(optional.map(Object::toString).orElse("not found")),
        Console::writeLine);
  }

  static Program<TodoContext, TodoError, Unit> markCompleted() {
    return pipe(
        promptId(),
        id -> update(id, entity -> entity.withState(COMPLETED)),
        _ -> writeLine("todo completed"));
  }

  static Program<TodoContext, TodoError, Integer> promptId() {
    return recover(
        pipe(
            prompt("Enter id"),
            Todo::parseInt
          ),
        _ -> promptId()
      );
  }

  static Program<TodoContext, TodoError, Integer> parseInt(String value) {
    return attempt(() -> Integer.parseInt(value), _ -> new NumberFormatError(value));
  }

  abstract class TodoContext implements Todo.Repository, Console.Service {

    private final Map<Integer, TodoEntity> repository = new HashMap<>();

    @Override
    public void create(TodoEntity todo) {
      repository.put(todo.id(), todo);
    }

    @Override
    public void update(int id, UnaryOperator<TodoEntity> update) {
      var todo = repository.get(id);
      repository.put(id, update.apply(todo));
    }

    @Override
    public Optional<TodoEntity> find(int id) {
      return Optional.ofNullable(repository.get(id));
    }

    @Override
    public List<TodoEntity> findAll() {
      return List.copyOf(repository.values());
    }

    @Override
    public void delete(int id) {
      repository.remove(id);
    }

    @Override
    public void deleteAll() {
      repository.clear();
    }
  }
}
