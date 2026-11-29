package com.demarket.location;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.location.LocationService.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Country → Province/Region → City → Area hierarchy and currency catalogue. Public (guest friendly). */
@RestController
@RequestMapping("/api/v1/locations")
@Tag(name = "Locations")
public class LocationController {

    private final LocationService service;

    public LocationController(LocationService service) {
        this.service = service;
    }

    @GetMapping("/countries")
    public List<CountryDto> countries(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.listActiveCountries();
    }

    @GetMapping("/countries/{countryId}/regions")
    public List<RegionDto> regions(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long countryId) {
        return service.listRegions(countryId);
    }

    @GetMapping("/regions/{regionId}/cities")
    public List<CityDto> cities(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long regionId) {
        return service.listCities(regionId);
    }

    @GetMapping("/cities/{cityId}/areas")
    public List<AreaDto> areas(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long cityId) {
        return service.listAreas(cityId);
    }

    @GetMapping("/currencies")
    public List<CurrencyDto> currencies(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.listCurrencies();
    }
}
