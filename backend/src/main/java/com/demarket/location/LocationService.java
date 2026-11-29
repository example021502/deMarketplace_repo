package com.demarket.location;

import com.demarket.common.exception.ApiException;
import com.demarket.location.LocationRepositories.*;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class LocationService {

    public record CurrencyDto(Long id, String code, String name, String symbol, int decimalPlaces) {}

    public record CountryDto(Long id, String code, String name, String phoneCountryCode, String defaultLanguage, CurrencyDto defaultCurrency) {}

    public record RegionDto(Long id, String name) {}

    public record CityDto(Long id, String name, Double latitude, Double longitude) {}

    public record AreaDto(Long id, String name, Double latitude, Double longitude) {}

    private final CurrencyRepository currencies;
    private final CountryRepository countries;
    private final RegionRepository regions;
    private final CityRepository cities;
    private final AreaRepository areas;

    public LocationService(CurrencyRepository currencies, CountryRepository countries, RegionRepository regions,
                           CityRepository cities, AreaRepository areas) {
        this.currencies = currencies;
        this.countries = countries;
        this.regions = regions;
        this.cities = cities;
        this.areas = areas;
    }

    @Cacheable("currencies")
    public List<CurrencyDto> listCurrencies() {
        return currencies.findAll().stream().map(LocationService::toDto).toList();
    }

    public Map<Long, CurrencyDto> currencyMap() {
        return listCurrencies().stream().collect(Collectors.toMap(CurrencyDto::id, Function.identity()));
    }

    public CurrencyDto currency(Long id) {
        CurrencyDto dto = currencyMap().get(id);
        if (dto == null) throw ApiException.badRequest("INVALID_CURRENCY", "Unknown currency.");
        return dto;
    }

    @Cacheable("countries")
    public List<CountryDto> listActiveCountries() {
        Map<Long, CurrencyDto> cur = currencyMap();
        return countries.findByIsActiveTrueOrderByCountryName().stream().map(c -> toDto(c, cur.get(c.getDefaultCurrencyId()))).toList();
    }

    public Country requireActiveCountry(Long id) {
        Country c = countries.findById(id).orElseThrow(() -> ApiException.badRequest("INVALID_COUNTRY", "Unknown country."));
        if (!c.isActive()) throw ApiException.badRequest("COUNTRY_NOT_AVAILABLE", "deMarket is not yet available in this country.");
        return c;
    }

    public Country requireCountry(Long id) {
        return countries.findById(id).orElseThrow(() -> ApiException.badRequest("INVALID_COUNTRY", "Unknown country."));
    }

    public List<RegionDto> listRegions(Long countryId) {
        return regions.findByCountryIdOrderByRegionName(countryId).stream().map(r -> new RegionDto(r.getId(), r.getRegionName())).toList();
    }

    public List<CityDto> listCities(Long regionId) {
        return cities.findByRegionIdOrderByCityName(regionId).stream()
                .map(c -> new CityDto(c.getId(), c.getCityName(), c.getLatitude(), c.getLongitude())).toList();
    }

    public List<AreaDto> listAreas(Long cityId) {
        return areas.findByCityIdOrderByAreaName(cityId).stream()
                .map(a -> new AreaDto(a.getId(), a.getAreaName(), a.getLatitude(), a.getLongitude())).toList();
    }

    /** Returns the city and verifies it belongs to the given country. */
    public City requireCityInCountry(Long cityId, Long countryId) {
        City city = cities.findById(cityId).orElseThrow(() -> ApiException.badRequest("INVALID_CITY", "Unknown city."));
        Region region = regions.findById(city.getRegionId()).orElseThrow();
        if (!region.getCountryId().equals(countryId)) {
            throw ApiException.badRequest("INVALID_CITY", "The city does not belong to the selected country.");
        }
        return city;
    }

    public Area requireAreaInCity(Long areaId, Long cityId) {
        Area area = areas.findById(areaId).orElseThrow(() -> ApiException.badRequest("INVALID_AREA", "Unknown area."));
        if (!area.getCityId().equals(cityId)) {
            throw ApiException.badRequest("INVALID_AREA", "The area does not belong to the selected city.");
        }
        return area;
    }

    public Map<Long, String> cityNames(Collection<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return cities.findAllById(ids).stream().collect(Collectors.toMap(City::getId, City::getCityName));
    }

    public Map<Long, String> areaNames(Collection<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return areas.findAllById(ids).stream().collect(Collectors.toMap(Area::getId, Area::getAreaName));
    }

    public Map<Long, String> countryNames(Collection<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return countries.findAllById(ids).stream().collect(Collectors.toMap(Country::getId, Country::getCountryName));
    }

    private static CurrencyDto toDto(Currency c) {
        return new CurrencyDto(c.getId(), c.getCurrencyCode(), c.getCurrencyName(), c.getCurrencySymbol(),
                c.getDecimalPlaces() == null ? 2 : c.getDecimalPlaces());
    }

    private static CountryDto toDto(Country c, CurrencyDto currency) {
        return new CountryDto(c.getId(), c.getCountryCode(), c.getCountryName(), c.getPhoneCountryCode(), c.getDefaultLanguage(), currency);
    }
}
