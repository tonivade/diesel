///usr/bin/env jbang "$0" "$@" ; exit $?
//DEPS com.github.tonivade:diesel:0.16-SNAPSHOT

/*
 * Copyright (c) 2025-2026, Antonio Gabriel Muñoz Conejo <me at tonivade dot es>
 * Distributed under the terms of the MIT License
 */
package examples;

import static com.github.tonivade.diesel.Combine.catchAll;
import static com.github.tonivade.diesel.Combine.pipe;
import static com.github.tonivade.diesel.Console.prompt;
import static com.github.tonivade.diesel.Console.writeLine;
import static com.github.tonivade.diesel.Logger.info;
import static com.github.tonivade.diesel.Logger.warn;
import static com.github.tonivade.diesel.Program.access;
import static com.github.tonivade.diesel.Program.failure;
import static com.github.tonivade.diesel.Program.inspect;
import static com.github.tonivade.diesel.Program.success;
import static com.github.tonivade.diesel.Program.succeed;
import static com.github.tonivade.diesel.Random.nextInt;
import static java.lang.System.getLogger;
import static java.lang.System.Logger.Level.ERROR;
import static java.lang.System.Logger.Level.INFO;
import static java.lang.System.Logger.Level.WARNING;
import static java.util.Comparator.comparingInt;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import com.github.tonivade.diesel.Console;
import com.github.tonivade.diesel.Logger;
import com.github.tonivade.diesel.Program;
import com.github.tonivade.diesel.Random;
import com.github.tonivade.diesel.Unit;

interface Weather {

  interface Service {
    Config readConfig();
    Optional<Forecast> getForecast(City city);
    void setForecast(City city, Forecast forecast);
    Optional<City> hottestCity();
  }

  sealed interface WeatherError {}

  record UnknownCity(String name) implements WeatherError {}

  record Forecast(int temperature) {}
  record City(String name) {}
  record CityForecast(City city, Forecast forecast) {}

  record Config(String host, int port) {}

  static <S extends Service, E extends WeatherError> Program<S, E, Config> readConfig() {
    return access(Service::readConfig);
  }

  static <S extends Service, E extends WeatherError> Program<S, E, Optional<Forecast>> getForecast(City city) {
    return access(service -> service.getForecast(city));
  }

  static <S extends Service, E extends WeatherError> Program<S, E, Unit> setForecast(City city, Forecast forecast) {
    return inspect(service -> service.setForecast(city, forecast));
  }

  static <S extends Service, E extends WeatherError> Program<S, E, Optional<City>> hottestCity() {
    return access(Service::hottestCity);
  }

  public static void main(String[] args) {
    program().eval(new WeatherContext());
  }

  static Program<WeatherContext, WeatherError, Unit> program() {
    return catchAll(
        pipe(
          hostAndPort(),
          _ -> loop()
        ),
        _ -> writeLine("Bye!")
      );
  }

  static Program<WeatherContext, WeatherError, Unit> loop() {
    return pipe(askAndFetchAndPrint(), _ -> printHottestCity())
        .foldMap(Weather::printError, _ -> loop());
  }

  static Program<WeatherContext, WeatherError, Unit> askAndFetchAndPrint() {
    return pipe(
        askCity()
          .tapError(error -> warn("Error: " + error))
          .tap(city -> info("getting city forecast: " + city)),
        city -> fetchForecast(city)
          .tap(cityForecast -> info("forecast received: " + cityForecast)),
        Weather::printForecastAndPersist);
  }

  static Program<WeatherContext, WeatherError, Unit> printHottestCity() {
    return pipe(
        hottestCity(),
        city -> writeLine("Hottest city so far: " + city.map(City::name).orElse("None"))
      );
  }

  static Program<WeatherContext, WeatherError, Unit> printError(WeatherError error) {
    return pipe(
        writeLine("Error: " + error),
        _ -> loop()
      );
  }

  static Program<WeatherContext, WeatherError, City> askCity() {
    return pipe(
        prompt("What city?"),
        Weather::cityByName
      );
  }

  static Program<WeatherContext, WeatherError, CityForecast> fetchForecast(City city) {
    return pipe(
        getForecast(city),
        forecast -> forecast.map(Program::<WeatherContext, WeatherError, Forecast>success).orElseGet(Weather::forecast),
        forecast -> success(new CityForecast(city, forecast))
      );
  }

  static Program<WeatherContext, WeatherError, Unit> printForecastAndPersist(CityForecast cityForecast) {
    return pipe(
        writeLine("Forecast for city " + cityForecast.city() + " is " + cityForecast.forecast()),
        _ -> setForecast(cityForecast.city(), cityForecast.forecast())
      );
  }

  static Program<WeatherContext, WeatherError, Forecast> forecast() {
    return pipe(
        nextInt(30),
        succeed(Forecast::new)
      );
  }

  static Program<WeatherContext, WeatherError, City> cityByName(String name) {
    return switch (name) {
      case "Madrid", "Getafe", "Elche" -> success(new City(name));
      default -> failure(new UnknownCity(name));
    };
  }

  static Program<WeatherContext, WeatherError, Unit> hostAndPort() {
    return pipe(
        readConfig(),
        config -> writeLine("conecting to " + config)
      );
  }

  final class WeatherContext implements Service, Console.Service, Random.Service, Logger.Service {

    private final Map<City, Forecast> map = new HashMap<>();

    @Override
    public Config readConfig() {
      return new Config("localhost", 8080);
    }

    @Override
    public Optional<Forecast> getForecast(City city) {
      return Optional.ofNullable(map.get(city));
    }

    @Override
    public void setForecast(City city, Forecast forecast) {
      map.put(city, forecast);
    }

    @Override
    public Optional<City> hottestCity() {
      return map.entrySet().stream()
        .max(comparingInt(entry -> entry.getValue().temperature()))
        .map(Map.Entry::getKey);
    }

    @Override
    public void info(String message) {
      getLogger("weather").log(INFO, message);
    }

    @Override
    public void warn(String message) {
      getLogger("weather").log(WARNING, message);
    }

    @Override
    public void error(String message, Throwable error) {
      getLogger("weather").log(ERROR, message);
    }
  }
}
