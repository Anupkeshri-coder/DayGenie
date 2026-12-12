package com.daygenie.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class WeatherService {

    // ── Injected configuration ────────────────────────────────────────────────

    @Value("${daygenie.weather.api.key}")
    private String apiKey;

    @Value("${daygenie.weather.api.url:https://api.openweathermap.org/data/2.5/forecast}")
    private String forecastUrl;

    @Value("${daygenie.weather.current.url:https://api.openweathermap.org/data/2.5/weather}")
    private String currentUrl;

    @Value("${daygenie.weather.aqi.url:https://api.openweathermap.org/data/2.5/air_pollution/forecast}")
    private String aqiUrl;

    @Value("${daygenie.weather.default.city:Kolkata,IN}")
    private String defaultCity;

    // IST = UTC+5:30
    private static final ZoneOffset IST = ZoneOffset.ofHoursMinutes(5, 30);

    private final RestTemplate restTemplate = new RestTemplate();

    // ── Weather information returned to the application ─────────────────────

    public record WeatherInfo(
            // Core weather information
            String summary,
            double temperature,
            double feelsLike,
            double windSpeedKmh,
            int humidity,
            double visibilityKm,
            int cloudCoverPct,
            double rainMmPerHour,
            String icon,

            // Weather condition flags
            boolean isRainy,
            boolean isHeavyRain,
            boolean isStormy,
            boolean isFoggy,
            boolean isExtreme,
            boolean isHeatAlert,
            boolean isWinterChill,

            // Air quality
            int aqiIndex,
            String aqiLabel,

            // Weather risk
            int weatherRiskPoints,

            // Travel advice
            boolean carryUmbrella,
            boolean wearSunscreen,
            boolean reducedVisibilityWarning,
            boolean airQualityWarning
    ) {
    }

    // ── Main method ───────────────────────────────────────────────────────────

    /**
     * Fetches weather for a city at the scheduled time.
     * Uses forecast data for future tasks and current weather for same-day tasks.
     */
    public WeatherInfo getWeather(String city, LocalDateTime scheduledTime) {

        if (!isApiKeyReady()) {
            log.warn(
                    "Weather API key not configured — returning stub. " +
                            "Configure daygenie.weather.api.key in application.properties"
            );
            return stub();
        }

        if (scheduledTime == null) {
            scheduledTime = LocalDateTime.now(IST);
        }

        String resolvedCity = defaultCity;

        if (city != null && !city.isBlank()) {

            String lower = city.toLowerCase();

            // Ignore generic task phrases that are not actual city names
            if (!lower.contains("go to")
                    && !lower.contains("college")
                    && !lower.contains("office")
                    && !lower.contains("school")) {

                resolvedCity = city;
            }
        }

        log.info("Weather lookup city = {}", resolvedCity);

        try {

            // Convert IST scheduled time to UTC
            LocalDateTime targetUtc =
                    scheduledTime
                            .atOffset(IST)
                            .withOffsetSameInstant(ZoneOffset.UTC)
                            .toLocalDateTime();

            boolean isFuture =
                    targetUtc.isAfter(
                            LocalDateTime.now(ZoneOffset.UTC).plusHours(1)
                    );

            Map<String, Object> rawWeather =
                    isFuture
                            ? fetchForecast(resolvedCity, targetUtc)
                            : fetchCurrent(resolvedCity);

            if (rawWeather == null) {
                log.warn(
                        "No weather data returned for city='{}' — using stub",
                        resolvedCity
                );
                return stub();
            }

            // Get exact coordinates for AQI lookup
            double[] latLon = extractLatLon(rawWeather);

            int aqiIndex =
                    fetchAqi(
                            latLon[0],
                            latLon[1],
                            targetUtc
                    );

            return buildWeatherInfo(rawWeather, aqiIndex);

        } catch (Exception e) {

            log.error(
                    "WeatherService error for city='{}': {}",
                    resolvedCity,
                    e.getMessage(),
                    e
            );

            return stub();
        }
    }

    // ── Forecast API ──────────────────────────────────────────────────────────

    /**
     * Calls OpenWeatherMap forecast API and selects the closest
     * forecast slot to the requested time.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> fetchForecast(
            String city,
            LocalDateTime targetUtc
    ) {

        String url =
                UriComponentsBuilder
                        .fromHttpUrl(forecastUrl)
                        .queryParam("q", city)
                        .queryParam("appid", apiKey)
                        .queryParam("units", "metric")
                        .queryParam("cnt", 40)
                        .toUriString();

        Map<String, Object> response =
                restTemplate.getForObject(url, Map.class);

        if (response == null) {
            return null;
        }

        List<Map<String, Object>> slots =
                (List<Map<String, Object>>) response.get("list");

        Map<String, Object> closest =
                pickClosestSlot(slots, targetUtc);

        // Add city coordinates to the selected forecast object
        // so that AQI can be fetched later.
        if (closest != null) {

            Map<String, Object> cityBlock =
                    (Map<String, Object>) response.get("city");

            if (cityBlock != null) {

                Map<String, Object> coord =
                        (Map<String, Object>) cityBlock.get("coord");

                if (coord != null) {
                    closest.put("__coord", coord);
                }
            }
        }

        return closest;
    }

    // ── Current weather API ───────────────────────────────────────────────────

    /**
     * Calls OpenWeatherMap current-weather API.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> fetchCurrent(String city) {

        log.info("Calling OpenWeatherMap for city = {}", city);

        String url =
                UriComponentsBuilder
                        .fromHttpUrl(currentUrl)
                        .queryParam("q", city)
                        .queryParam("appid", apiKey)
                        .queryParam("units", "metric")
                        .toUriString();

        Map<String, Object> response =
                restTemplate.getForObject(url, Map.class);

        if (response != null) {
            // Current weather response contains coordinates at the root.
            // Copy them into the same field used by forecast responses.
            response.put("__coord", response.get("coord"));
        }

        return response;
    }

    // ── Air Quality API ───────────────────────────────────────────────────────

    /**
     * Fetches OpenWeatherMap Air Pollution API data.
     *
     * Returns:
     * 1 = Good
     * 2 = Fair
     * 3 = Moderate
     * 4 = Poor
     * 5 = Very Poor
     *
     * Returns 0 when AQI cannot be retrieved.
     */
    @SuppressWarnings("unchecked")
    private int fetchAqi(
            double lat,
            double lon,
            LocalDateTime targetUtc
    ) {

        if (lat == 0.0 && lon == 0.0) {
            return 0;
        }

        try {

            String url =
                    UriComponentsBuilder
                            .fromHttpUrl(aqiUrl)
                            .queryParam("lat", lat)
                            .queryParam("lon", lon)
                            .queryParam("appid", apiKey)
                            .toUriString();

            Map<String, Object> response =
                    restTemplate.getForObject(url, Map.class);

            if (response == null) {
                return 0;
            }

            List<Map<String, Object>> list =
                    (List<Map<String, Object>>) response.get("list");

            if (list == null || list.isEmpty()) {
                return 0;
            }

            Map<String, Object> closest =
                    pickClosestSlot(list, targetUtc);

            if (closest == null) {
                return 0;
            }

            Map<String, Object> main =
                    (Map<String, Object>) closest.get("main");

            return main == null
                    ? 0
                    : ((Number) main.get("aqi")).intValue();

        } catch (Exception e) {

            log.debug(
                    "AQI fetch failed (non-fatal): {}",
                    e.getMessage()
            );

            return 0;
        }
    }

    // ── Build WeatherInfo ─────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private WeatherInfo buildWeatherInfo(
            Map<String, Object> data,
            int aqiIndex
    ) {

        // ── Weather description ──────────────────────────────────────────────

        List<Map<String, Object>> weatherArr =
                (List<Map<String, Object>>) data.get("weather");

        String description = "";
        String icon = "01d";

        if (weatherArr != null && !weatherArr.isEmpty()) {

            description =
                    strOf(
                            weatherArr
                                    .get(0)
                                    .get("description")
                    );

            icon =
                    strOf(
                            weatherArr
                                    .get(0)
                                    .get("icon")
                    );
        }

        // ── Main weather data ────────────────────────────────────────────────

        Map<String, Object> main =
                (Map<String, Object>) data.get("main");

        double temperature =
                main != null
                        ? numOf(main.get("temp"))
                        : 25.0;

        double feelsLike =
                main != null
                        ? numOf(main.get("feels_like"))
                        : 25.0;

        int humidity =
                main != null && main.get("humidity") instanceof Number
                        ? ((Number) main.get("humidity")).intValue()
                        : 60;

        // ── Wind ─────────────────────────────────────────────────────────────

        Map<String, Object> wind =
                (Map<String, Object>) data.get("wind");

        double windMs =
                wind != null
                        ? numOf(wind.get("speed"))
                        : 0.0;

        double windKmh = windMs * 3.6;

        // ── Visibility ──────────────────────────────────────────────────────

        double visibilityKm = 10.0;

        Object visibilityRaw =
                data.get("visibility");

        if (visibilityRaw != null) {

            visibilityKm =
                    Math.min(
                            numOf(visibilityRaw) / 1000.0,
                            10.0
                    );
        }

        // ── Clouds ───────────────────────────────────────────────────────────

        Map<String, Object> clouds =
                (Map<String, Object>) data.get("clouds");

        int cloudCover =
                clouds != null && clouds.get("all") instanceof Number
                        ? ((Number) clouds.get("all")).intValue()
                        : 0;

        // ── Rain ─────────────────────────────────────────────────────────────

        double rainMm = 0.0;

        Map<String, Object> rainBlock =
                (Map<String, Object>) data.get("rain");

        if (rainBlock != null) {

            Object rain3h =
                    rainBlock.get("3h");

            Object rain1h =
                    rainBlock.get("1h");

            if (rain3h != null) {

                rainMm =
                        numOf(rain3h) / 3.0;

            } else if (rain1h != null) {

                rainMm =
                        numOf(rain1h);
            }
        }

        // ── Weather conditions ───────────────────────────────────────────────

        String descriptionLower =
                description.toLowerCase();

        boolean rainy =
                descriptionLower.contains("rain")
                        || descriptionLower.contains("drizzle")
                        || rainMm > 0.1;

        boolean heavyRain =
                rainy && rainMm > 7.5;

        boolean stormy =
                descriptionLower.contains("thunderstorm")
                        || descriptionLower.contains("storm");

        boolean foggy =
                descriptionLower.contains("fog")
                        || descriptionLower.contains("mist")
                        || visibilityKm < 1.0;

        boolean heatAlert =
                feelsLike > 42.0;

        boolean winterChill =
                feelsLike < 10.0;

        boolean extreme =
                stormy
                        || temperature > 45.0
                        || temperature < 5.0
                        || windKmh > 65.0
                        || descriptionLower.contains("blizzard");

        // ── Heat index ───────────────────────────────────────────────────────

        if (temperature > 27 && humidity > 80) {

            double heatIndex =
                    computeHeatIndex(
                            temperature,
                            humidity
                    );

            feelsLike =
                    Math.max(
                            feelsLike,
                            heatIndex
                    );
        }

        // ── AQI ──────────────────────────────────────────────────────────────

        String aqiLabel =
                getAqiLabel(aqiIndex);

        boolean airQualityWarning =
                aqiIndex >= 4;

        // ── Risk calculation ────────────────────────────────────────────────

        int riskPoints =
                computeWeatherRisk(
                        rainy,
                        heavyRain,
                        stormy,
                        foggy,
                        extreme,
                        heatAlert,
                        windKmh,
                        aqiIndex
                );

        // ── Travel advice ───────────────────────────────────────────────────

        boolean carryUmbrella =
                rainy || stormy;

        boolean wearSunscreen =
                !rainy && temperature > 35;

        boolean reducedVisibilityWarning =
                foggy || visibilityKm < 2.0;

        return new WeatherInfo(
                capitalize(description),
                temperature,
                feelsLike,
                windKmh,
                humidity,
                visibilityKm,
                cloudCover,
                rainMm,
                icon,

                rainy,
                heavyRain,
                stormy,
                foggy,
                extreme,
                heatAlert,
                winterChill,

                aqiIndex,
                aqiLabel,

                riskPoints,

                carryUmbrella,
                wearSunscreen,
                reducedVisibilityWarning,
                airQualityWarning
        );
    }

    // ── Weather risk calculator ──────────────────────────────────────────────

    private int computeWeatherRisk(
            boolean rainy,
            boolean heavyRain,
            boolean stormy,
            boolean foggy,
            boolean extreme,
            boolean heatAlert,
            double windKmh,
            int aqi
    ) {

        int points = 0;

        if (stormy) {
            points += 50;
        } else if (heavyRain) {
            points += 40;
        } else if (rainy) {
            points += 20;
        }

        if (foggy) {
            points += 25;
        }

        if (extreme && !stormy) {
            points += 30;
        }

        if (heatAlert) {
            points += 15;
        }

        if (windKmh > 50) {
            points += 20;
        } else if (windKmh > 30) {
            points += 10;
        }

        if (aqi == 4) {
            points += 10;
        }

        if (aqi >= 5) {
            points += 20;
        }

        return Math.min(points, 100);
    }

    // ── Heat index ────────────────────────────────────────────────────────────

    /**
     * Calculates simplified Steadman heat index.
     *
     * Temperature is provided in Celsius.
     * Relative humidity is provided as a percentage.
     */
    private double computeHeatIndex(
            double temperatureC,
            int relativeHumidity
    ) {

        double fahrenheit =
                temperatureC * 9.0 / 5.0 + 32;

        double heatIndex =
                -42.379
                        + 2.04901523 * fahrenheit
                        + 10.14333127 * relativeHumidity
                        - 0.22475541 * fahrenheit * relativeHumidity
                        - 0.00683783 * fahrenheit * fahrenheit
                        - 0.05481717 * relativeHumidity * relativeHumidity
                        + 0.00122874 * fahrenheit * fahrenheit * relativeHumidity
                        + 0.00085282 * fahrenheit * relativeHumidity * relativeHumidity
                        - 0.00000199 * fahrenheit * fahrenheit
                        * relativeHumidity * relativeHumidity;

        return (heatIndex - 32) * 5.0 / 9.0;
    }

    // ── Extract exact coordinates ────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private double[] extractLatLon(
            Map<String, Object> data
    ) {

        try {

            Map<String, Object> coordinates =
                    (Map<String, Object>) data.get("__coord");

            if (coordinates == null) {
                return new double[]{0.0, 0.0};
            }

            double latitude =
                    numOf(coordinates.get("lat"));

            double longitude =
                    numOf(coordinates.get("lon"));

            return new double[]{
                    latitude,
                    longitude
            };

        } catch (Exception e) {

            log.debug(
                    "Could not extract weather coordinates: {}",
                    e.getMessage()
            );

            return new double[]{0.0, 0.0};
        }
    }

    // ── Find closest forecast slot ───────────────────────────────────────────

    private Map<String, Object> pickClosestSlot(
            List<Map<String, Object>> list,
            LocalDateTime targetUtc
    ) {

        if (list == null || list.isEmpty()) {
            return null;
        }

        Map<String, Object> best = null;

        long bestDifference =
                Long.MAX_VALUE;

        for (Map<String, Object> entry : list) {

            Object timestamp =
                    entry.get("dt");

            if (!(timestamp instanceof Number)) {
                continue;
            }

            long epochSeconds =
                    ((Number) timestamp).longValue();

            LocalDateTime slotTime =
                    LocalDateTime.ofEpochSecond(
                            epochSeconds,
                            0,
                            ZoneOffset.UTC
                    );

            long difference =
                    Math.abs(
                            Duration
                                    .between(
                                            slotTime,
                                            targetUtc
                                    )
                                    .toMinutes()
                    );

            if (difference < bestDifference) {

                bestDifference = difference;
                best = entry;
            }
        }

        return best;
    }

    // ── API key validation ───────────────────────────────────────────────────

    private boolean isApiKeyReady() {

        return apiKey != null
                && !apiKey.isBlank()
                && !apiKey.startsWith("YOUR_")
                && !apiKey.equalsIgnoreCase("changeme");
    }

    // ── Utility methods ──────────────────────────────────────────────────────

    private double numOf(Object value) {

        return value instanceof Number
                ? ((Number) value).doubleValue()
                : 0.0;
    }

    private String strOf(Object value) {

        return value == null
                ? ""
                : value.toString();
    }

    private String capitalize(String value) {

        if (value == null || value.isEmpty()) {
            return "Unknown";
        }

        return Character.toUpperCase(value.charAt(0))
                + value.substring(1);
    }

    private String getAqiLabel(int aqi) {

        return switch (aqi) {
            case 1 -> "Good";
            case 2 -> "Fair";
            case 3 -> "Moderate";
            case 4 -> "Poor";
            case 5 -> "Very Poor";
            default -> "N/A";
        };
    }

    // ── Fallback weather information ─────────────────────────────────────────

    private WeatherInfo stub() {

        return new WeatherInfo(
                "Weather data unavailable — configure API key",

                30.0,
                33.0,
                12.0,
                75,
                8.0,
                40,
                0.0,
                "01d",

                false,
                false,
                false,
                false,
                false,
                false,
                false,

                0,
                "N/A",

                0,

                false,
                false,
                false,
                false
        );
    }
}