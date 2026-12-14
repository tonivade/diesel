/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package com.github.tonivade.diesel.examples;

import static com.github.tonivade.diesel.examples.Todo.program;
import static com.github.tonivade.diesel.examples.Todo.State.COMPLETED;
import static com.github.tonivade.diesel.examples.Todo.State.NOT_COMPLETED;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.tonivade.diesel.examples.Todo.TodoEntity;

import java.io.EOFException;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoSettings;

@MockitoSettings
class TodoTest {

  @Test
  void shouldCreateTodo(@Mock Todo.TodoContext context) throws EOFException {
    when(context.readLine()).thenReturn("1", "buy milk", "7");

    program().eval(context);

    var inOrder = inOrder(context);
    inOrder.verify(context).create(new TodoEntity(1, "buy milk", NOT_COMPLETED));
    inOrder.verify(context).writeLine("Bye!");
  }

  @Test
  void shouldKeepIncrementingIdsAcrossIterations(@Mock Todo.TodoContext context) throws EOFException {
    when(context.readLine()).thenReturn(
        "1", "buy milk",
        "1", "buy bread",
        "7");

    program().eval(context);

    var inOrder = inOrder(context);
    inOrder.verify(context).create(new TodoEntity(1, "buy milk", NOT_COMPLETED));
    inOrder.verify(context).create(new TodoEntity(2, "buy bread", NOT_COMPLETED));
    inOrder.verify(context).writeLine("Bye!");
  }

  @Test
  void shouldFindAllTodos(@Mock Todo.TodoContext context) throws EOFException {
    var todos = List.of(
        new TodoEntity(1, "buy milk", NOT_COMPLETED),
        new TodoEntity(2, "buy bread", COMPLETED));

    when(context.readLine()).thenReturn("2", "7");
    when(context.findAll()).thenReturn(todos);

    program().eval(context);

    verify(context).findAll();
    verify(context).writeLine(
        "TodoEntity[id=1, title=buy milk, state=NOT_COMPLETED]\n" +
        "TodoEntity[id=2, title=buy bread, state=COMPLETED]");
  }

  @Test
  void shouldFindTodo(@Mock Todo.TodoContext context) throws EOFException {
    var todo = new TodoEntity(1, "buy milk", NOT_COMPLETED);

    when(context.readLine()).thenReturn("3", "1", "7");
    when(context.find(1)).thenReturn(Optional.of(todo));

    program().eval(context);

    verify(context).find(1);
    verify(context).writeLine(todo.toString());
  }

  @Test
  void shouldPrintNotFoundWhenTodoDoesNotExist(@Mock Todo.TodoContext context) throws EOFException {
    when(context.readLine()).thenReturn("3", "42", "7");
    when(context.find(42)).thenReturn(Optional.empty());

    program().eval(context);

    verify(context).find(42);
    verify(context).writeLine("not found");
  }

  @Test
  void shouldDeleteTodo(@Mock Todo.TodoContext context) throws EOFException {
    when(context.readLine()).thenReturn("4", "1", "7");

    program().eval(context);

    verify(context).delete(1);
    verify(context).writeLine("todo removed");
  }

  @Test
  void shouldDeleteAllTodos(@Mock Todo.TodoContext context) throws EOFException {
    when(context.readLine()).thenReturn("5", "7");

    program().eval(context);

    verify(context).deleteAll();
    verify(context).writeLine("all todo removed");
  }

  @Test
  void shouldMarkTodoAsCompleted(@Mock Todo.TodoContext context) throws EOFException {
    when(context.readLine()).thenReturn("6", "1", "7");

    program().eval(context);

    verify(context).update(eq(1), any());
    verify(context).writeLine("todo completed");
  }

  @Test
  void shouldRecoverFromInvalidOption(@Mock Todo.TodoContext context) throws EOFException {
    when(context.readLine()).thenReturn("99", "7");

    program().eval(context);

    var inOrder = inOrder(context);
    inOrder.verify(context).writeLine("error: InvalidOption[action=99]");
    inOrder.verify(context).writeLine("Bye!");
  }

  @Test
  void shouldRecoverFromInvalidMenuInput(@Mock Todo.TodoContext context) throws EOFException {
    when(context.readLine()).thenReturn("invalid", "7");

    program().eval(context);

    var inOrder = inOrder(context);
    inOrder.verify(context).writeLine(
        "error: NumberFormatError[input=invalid]");
    inOrder.verify(context).writeLine("Menu");
    inOrder.verify(context).writeLine("Bye!");
  }

  @Test
  void shouldRetryWhenInvalidIdIsEntered(@Mock Todo.TodoContext context) throws EOFException {
    when(context.readLine()).thenReturn("3", "invalid", "42", "7");
    when(context.find(42)).thenReturn(Optional.empty());

    program().eval(context);

    verify(context).find(42);
    verify(context).writeLine("not found");
  }

  @Test
  void shouldResetIdsWhenProgramIsEvaluatedAgain(@Mock Todo.TodoContext context)
      throws EOFException {
    when(context.readLine()).thenReturn(
        "1", "first",
        "7",
        "1", "second",
        "7");

    var program = program();

    program.eval(context);
    program.eval(context);

    var inOrder = inOrder(context);
    inOrder.verify(context).create(new TodoEntity(1, "first", NOT_COMPLETED));
    inOrder.verify(context).create(new TodoEntity(1, "second", NOT_COMPLETED));
  }
}