package com.demarket.location;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Spring Data repositories of the Location module. */
public final class LocationRepositories {
    private LocationRepositories() {}

    public interface CurrencyRepository extends JpaRepository<Currency, Long> {
        Optional<Currency> findByCurrencyCode(String code);
    }

    public interface CountryRepository extends JpaRepository<Country, Long> {
        List<Country> findByIsActiveTrueOrderByCountryName();

        Optional<Country> findByCountryCode(String code);
    }

    public interface RegionRepository extends JpaRepository<Region, Long> {
        List<Region> findByCountryIdOrderByRegionName(Long countryId);
    }

    public interface CityRepository extends JpaRepository<City, Long> {
        List<City> findByRegionIdOrderByCityName(Long regionId);
    }

    public interface AreaRepository extends JpaRepository<Area, Long> {
        List<Area> findByCityIdOrderByAreaName(Long cityId);
    }
}
