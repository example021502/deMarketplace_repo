import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/widgets.dart';
import '../../models/models.dart';

class LocationSelection {
  const LocationSelection({this.countryId, this.regionId, this.cityId, this.areaId, this.cityName, this.areaName, this.latitude, this.longitude});
  final int? countryId;
  final int? regionId;
  final int? cityId;
  final int? areaId;
  final String? cityName;
  final String? areaName;
  final double? latitude;
  final double? longitude;
}

/// Cascading country -> province -> city -> (optional) area dropdowns fed by the backend's reference data.
class LocationPicker extends ConsumerStatefulWidget {
  const LocationPicker({super.key, required this.onChanged, this.initialCountryId, this.showArea = false, this.requireCity = true, this.cityLabel = 'City / town'});

  final ValueChanged<LocationSelection> onChanged;
  final int? initialCountryId;
  final bool showArea;
  final bool requireCity;
  final String cityLabel;

  @override
  ConsumerState<LocationPicker> createState() => _LocationPickerState();
}

class _LocationPickerState extends ConsumerState<LocationPicker> {
  int? _country;
  int? _region;
  int? _city;
  int? _area;

  @override
  void initState() {
    super.initState();
    _country = widget.initialCountryId;
  }

  void _emit(List<Place> cities, List<Place> areas) {
    final city = cities.where((c) => c.id == _city).firstOrNull;
    final area = areas.where((a) => a.id == _area).firstOrNull;
    widget.onChanged(LocationSelection(
      countryId: _country,
      regionId: _region,
      cityId: _city,
      areaId: _area,
      cityName: city?.name,
      areaName: area?.name,
      latitude: area?.latitude ?? city?.latitude,
      longitude: area?.longitude ?? city?.longitude,
    ));
  }

  @override
  Widget build(BuildContext context) {
    final countries = ref.watch(countriesProvider);
    return countries.when(
      loading: () => const LinearProgressIndicator(),
      error: (e, _) => ErrorView(error: e, onRetry: () => ref.invalidate(countriesProvider)),
      data: (list) {
        _country ??= list.where((c) => c.code == 'ZW').firstOrNull?.id ?? list.firstOrNull?.id;
        final regions = _country == null ? const AsyncData<List<Place>>([]) : ref.watch(regionsProvider(_country!));
        final cities = _region == null ? const AsyncData<List<Place>>([]) : ref.watch(citiesProvider(_region!));
        final areas = (_city == null || !widget.showArea) ? const AsyncData<List<Place>>([]) : ref.watch(areasProvider(_city!));
        return Column(children: [
          DropdownButtonFormField<int>(
            key: ValueKey('country-$_country'),
            initialValue: _country,
            isExpanded: true,
            decoration: const InputDecoration(labelText: 'Country'),
            items: [for (final c in list) DropdownMenuItem(value: c.id, child: Text(c.name))],
            onChanged: (v) => setState(() {
              _country = v;
              _region = null;
              _city = null;
              _area = null;
              widget.onChanged(LocationSelection(countryId: v));
            }),
          ),
          const SizedBox(height: 12),
          DropdownButtonFormField<int>(
            key: ValueKey('region-$_country-$_region-${regions.value?.length}'),
            initialValue: regions.value?.any((r) => r.id == _region) == true ? _region : null,
            isExpanded: true,
            decoration: const InputDecoration(labelText: 'Province'),
            items: [for (final r in regions.value ?? const <Place>[]) DropdownMenuItem(value: r.id, child: Text(r.name))],
            onChanged: (v) => setState(() {
              _region = v;
              _city = null;
              _area = null;
              widget.onChanged(LocationSelection(countryId: _country, regionId: v));
            }),
            validator: (v) => widget.requireCity && v == null ? 'Choose a province' : null,
          ),
          const SizedBox(height: 12),
          DropdownButtonFormField<int>(
            key: ValueKey('city-$_region-$_city-${cities.value?.length}'),
            initialValue: cities.value?.any((c) => c.id == _city) == true ? _city : null,
            isExpanded: true,
            decoration: InputDecoration(labelText: widget.cityLabel),
            items: [for (final c in cities.value ?? const <Place>[]) DropdownMenuItem(value: c.id, child: Text(c.name))],
            onChanged: (v) => setState(() {
              _city = v;
              _area = null;
              _emit(cities.value ?? const [], const []);
            }),
            validator: (v) => widget.requireCity && v == null ? 'Choose a city' : null,
          ),
          if (widget.showArea) ...[
            const SizedBox(height: 12),
            DropdownButtonFormField<int>(
              key: ValueKey('area-$_city-$_area-${areas.value?.length}'),
              initialValue: areas.value?.any((a) => a.id == _area) == true ? _area : null,
              isExpanded: true,
              decoration: const InputDecoration(labelText: 'Suburb / area (optional)'),
              items: [for (final a in areas.value ?? const <Place>[]) DropdownMenuItem(value: a.id, child: Text(a.name))],
              onChanged: (v) => setState(() {
                _area = v;
                _emit(cities.value ?? const [], areas.value ?? const []);
              }),
            ),
          ],
        ]);
      },
    );
  }
}
