package org.homeruntime.tv;

record WeatherBadge(int icon, int label) {
    static WeatherBadge condition(String state) {
        return switch (state) {
            case "sunny" -> new WeatherBadge(R.drawable.ic_weather_sun, R.string.weather_sunny);
            case "clear-night" -> new WeatherBadge(R.drawable.ic_weather_moon, R.string.weather_clear_night);
            case "partlycloudy" -> new WeatherBadge(R.drawable.ic_weather_partial, R.string.weather_partly_cloudy);
            case "rainy", "pouring" -> new WeatherBadge(R.drawable.ic_weather_rain, R.string.weather_rain);
            case "lightning", "lightning-rainy" -> new WeatherBadge(R.drawable.ic_weather_storm, R.string.weather_storm);
            case "snowy", "snowy-rainy", "hail" -> new WeatherBadge(R.drawable.ic_weather_snow, R.string.weather_frozen);
            case "windy", "windy-variant" -> new WeatherBadge(R.drawable.ic_weather_wind, R.string.weather_windy);
            case "fog" -> new WeatherBadge(R.drawable.ic_weather_fog, R.string.weather_fog);
            case "cloudy" -> new WeatherBadge(R.drawable.ic_weather_cloud, R.string.weather_cloudy);
            default -> new WeatherBadge(R.drawable.ic_weather_cloud, R.string.weather_condition_unknown);
        };
    }
}
