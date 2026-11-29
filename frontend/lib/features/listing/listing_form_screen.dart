import 'package:flutter/foundation.dart' show kIsWeb;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart';

import '../../core/config.dart';
import '../../core/device_location.dart';
import '../../core/format.dart';
import '../../core/network/api_exception.dart';
import '../../core/providers.dart';
import '../../core/widgets.dart';
import '../common/category_picker.dart';
import '../common/location_picker.dart';

class _Photo {
  _Photo({this.url, this.bytes, this.uploading = false});
  String? url;
  final Uint8List? bytes;
  bool uploading;
  bool failed = false;
}

/// Create a listing, or edit one when [editId] is given.
class ListingFormScreen extends ConsumerStatefulWidget {
  const ListingFormScreen({super.key, this.editId});
  final String? editId;

  @override
  ConsumerState<ListingFormScreen> createState() => _ListingFormScreenState();
}

class _ListingFormScreenState extends ConsumerState<ListingFormScreen> {
  final _form = GlobalKey<FormState>();
  final _title = TextEditingController();
  final _desc = TextEditingController();
  final _price = TextEditingController();
  final _photos = <_Photo>[];
  final _picker = ImagePicker();

  int? _categoryId;
  int? _currencyId;
  String? _categoryPath;
  String _condition = 'GOOD';
  bool _negotiable = false;
  LocationSelection _loc = const LocationSelection();
  bool _changeLocation = true;
  int? _existingCountry, _existingCity, _existingArea;
  String? _existingPlace;
  double? _lat, _lng;
  bool _loading = false;
  bool _saving = false;
  bool _wasDraft = false;
  ApiException? _error;

  bool get _isEdit => widget.editId != null;

  @override
  void initState() {
    super.initState();
    if (_isEdit) _loadExisting();
  }

  @override
  void dispose() {
    _title.dispose();
    _desc.dispose();
    _price.dispose();
    super.dispose();
  }

  Future<void> _loadExisting() async {
    setState(() => _loading = true);
    try {
      final l = await ref.read(apiProvider).listing(widget.editId!);
      _title.text = l.title;
      _desc.text = l.description;
      _price.text = l.price == l.price.roundToDouble() ? l.price.toStringAsFixed(0) : l.price.toString();
      _categoryId = l.category?.id;
      _categoryPath = l.category?.name;
      _condition = l.condition ?? 'GOOD';
      _negotiable = l.negotiable;
      _currencyId = l.currency?.id;
      _existingCountry = l.country?.id;
      _existingCity = l.city?.id;
      _existingArea = l.area?.id;
      _existingPlace = l.location.isEmpty ? l.city?.name : l.location;
      _changeLocation = false;
      _lat = l.latitude;
      _lng = l.longitude;
      _wasDraft = l.status == 'DRAFT';
      _photos.addAll(l.images.map((i) => _Photo(url: i.url)));
    } catch (e) {
      _error = ApiException.from(e);
    }
    if (mounted) setState(() => _loading = false);
  }

  Future<void> _addPhotos() async {
    final room = AppConfig.maxListingImages - _photos.length;
    if (room <= 0) {
      showInfo(context, 'You can add up to ${AppConfig.maxListingImages} photos.');
      return;
    }
    final picked = await _picker.pickMultiImage(maxWidth: 1600, imageQuality: 85);
    for (final file in picked.take(room)) {
      final photo = _Photo(bytes: await file.readAsBytes(), uploading: true);
      setState(() => _photos.add(photo));
      _upload(photo, file);
    }
  }

  Future<void> _takePhoto() async {
    if (_photos.length >= AppConfig.maxListingImages) return;
    final file = await _picker.pickImage(source: ImageSource.camera, maxWidth: 1600, imageQuality: 85);
    if (file == null) return;
    final photo = _Photo(bytes: await file.readAsBytes(), uploading: true);
    setState(() => _photos.add(photo));
    _upload(photo, file);
  }

  Future<void> _upload(_Photo photo, XFile file) async {
    try {
      final url = await ref.read(apiProvider).uploadImage(file);
      photo.url = url;
    } catch (e) {
      photo.failed = true;
      if (mounted) showError(context, e);
    }
    photo.uploading = false;
    if (mounted) setState(() {});
  }

  Future<void> _useMyLocation() async {
    try {
      final p = await currentPosition();
      setState(() {
        _lat = p.lat;
        _lng = p.lng;
      });
      if (mounted) showInfo(context, 'Location saved. Buyers only see an approximate area.');
    } catch (e) {
      if (mounted) showInfo(context, '$e');
    }
  }

  Future<void> _save({required bool draft}) async {
    if (!_form.currentState!.validate()) return;
    if (_categoryId == null) {
      showInfo(context, 'Choose a category.');
      return;
    }
    if (_photos.any((p) => p.uploading)) {
      showInfo(context, 'Please wait for the photos to finish uploading.');
      return;
    }
    final urls = _photos.where((p) => p.url != null).map((p) => p.url!).toList();
    if (!draft && urls.isEmpty) {
      showInfo(context, 'Add at least one photo.');
      return;
    }
    final countryId = _changeLocation ? _loc.countryId : _existingCountry;
    final cityId = _changeLocation ? _loc.cityId : _existingCity;
    final areaId = _changeLocation ? _loc.areaId : _existingArea;
    if (countryId == null || cityId == null) {
      showInfo(context, 'Choose where the item is.');
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final body = {
        'title': _title.text.trim(),
        'description': _desc.text.trim(),
        'categoryId': _categoryId,
        'price': double.parse(_price.text.trim()),
        'currencyId': _currencyId,
        'condition': _condition,
        'negotiable': _negotiable,
        'countryId': countryId,
        'cityId': cityId,
        'locationId': ?areaId,
        'latitude': _lat ?? (_changeLocation ? _loc.latitude : null),
        'longitude': _lng ?? (_changeLocation ? _loc.longitude : null),
        'imageUrls': urls,
        'saveAsDraft': draft,
      }..removeWhere((k, v) => v == null);
      final saved = await ref.read(apiProvider).saveListing(widget.editId, body);
      if (!mounted) return;
      showInfo(context, draft ? 'Saved as draft.' : (saved.status == 'PENDING_MODERATION' ? 'Submitted - it will go live after review.' : 'Your listing is live!'));
      if (_isEdit) {
        context.pop();
      } else {
        context.go('/listing/${saved.id}');
      }
    } catch (e) {
      if (mounted) setState(() => _error = ApiException.from(e));
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final fe = _error?.fieldErrors ?? const {};
    final t = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: Text(_isEdit ? 'Edit listing' : 'Sell an item')),
      body: _loading
          ? const LoadingView()
          : SafeArea(
              child: Form(
                key: _form,
                child: ListView(padding: const EdgeInsets.all(16), children: [
                  Text('Photos (${_photos.length}/${AppConfig.maxListingImages})', style: t.textTheme.titleSmall),
                  const SizedBox(height: 8),
                  SizedBox(
                    height: 96,
                    child: ListView(scrollDirection: Axis.horizontal, children: [
                      _AddTile(icon: Icons.add_photo_alternate_outlined, label: 'Gallery', onTap: _addPhotos),
                      if (!kIsWeb) _AddTile(icon: Icons.photo_camera_outlined, label: 'Camera', onTap: _takePhoto),
                      for (var i = 0; i < _photos.length; i++) _PhotoTile(photo: _photos[i], first: i == 0, onRemove: () => setState(() => _photos.removeAt(i))),
                    ]),
                  ),
                  if (_photos.isNotEmpty) Padding(padding: const EdgeInsets.only(top: 4), child: Text('The first photo is the cover.', style: t.textTheme.bodySmall)),
                  const SizedBox(height: 16),
                  TextFormField(
                    controller: _title,
                    maxLength: 200,
                    textCapitalization: TextCapitalization.sentences,
                    decoration: InputDecoration(labelText: 'Title', hintText: 'e.g. Samsung Galaxy S21, 128GB', errorText: fe['title']),
                    validator: (v) => (v == null || v.trim().length < 5) ? 'At least 5 characters' : null,
                  ),
                  const SizedBox(height: 8),
                  InkWell(
                    onTap: () async {
                      final c = await pickCategory(context);
                      if (c != null) setState(() { _categoryId = c.id; _categoryPath = c.path; });
                    },
                    child: InputDecorator(
                      decoration: const InputDecoration(labelText: 'Category', suffixIcon: Icon(Icons.arrow_drop_down)),
                      child: Text(_categoryPath ?? 'Choose a category', style: TextStyle(color: _categoryPath == null ? t.hintColor : null)),
                    ),
                  ),
                  const SizedBox(height: 16),
                  Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    SizedBox(
                      width: 110,
                      child: ref.watch(currenciesProvider).when(
                            loading: () => const SizedBox(height: 56, child: Center(child: CircularProgressIndicator(strokeWidth: 2))),
                            error: (_, _) => const SizedBox.shrink(),
                            data: (list) => DropdownButtonFormField<int>(
                              key: ValueKey('cur-$_currencyId-${list.length}'),
                              initialValue: list.any((c) => c.id == _currencyId) ? _currencyId : null,
                              isExpanded: true,
                              decoration: const InputDecoration(labelText: 'Currency'),
                              hint: const Text('Auto'),
                              items: [for (final c in list) DropdownMenuItem(value: c.id, child: Text(c.code))],
                              onChanged: (v) => setState(() => _currencyId = v),
                            ),
                          ),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: TextFormField(
                        controller: _price,
                        keyboardType: const TextInputType.numberWithOptions(decimal: true),
                        inputFormatters: [FilteringTextInputFormatter.allow(RegExp(r'^\d{0,12}(\.\d{0,2})?'))],
                        decoration: InputDecoration(labelText: 'Price', errorText: fe['price']),
                        validator: (v) => (double.tryParse(v?.trim() ?? '') == null) ? 'Enter a price' : null,
                      ),
                    ),
                  ]),
                  const SizedBox(height: 12),
                  DropdownButtonFormField<String>(
                    initialValue: _condition,
                    isExpanded: true,
                    decoration: const InputDecoration(labelText: 'Condition'),
                    items: [for (final c in conditions) DropdownMenuItem(value: c, child: Text(conditionLabel(c)))],
                    onChanged: (v) => setState(() => _condition = v ?? _condition),
                  ),
                  SwitchListTile(contentPadding: EdgeInsets.zero, title: const Text('Price is negotiable'), value: _negotiable, onChanged: (v) => setState(() => _negotiable = v)),
                  TextFormField(
                    controller: _desc,
                    maxLines: 6,
                    maxLength: 5000,
                    textCapitalization: TextCapitalization.sentences,
                    decoration: InputDecoration(labelText: 'Description', alignLabelWithHint: true, hintText: 'Condition, age, what is included, reason for selling...', errorText: fe['description']),
                    validator: (v) => (v == null || v.trim().length < 10) ? 'At least 10 characters' : null,
                  ),
                  const SizedBox(height: 8),
                  Text('Where is the item?', style: t.textTheme.titleSmall),
                  const SizedBox(height: 8),
                  if (!_changeLocation)
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      leading: const Icon(Icons.place_outlined),
                      title: Text(_existingPlace ?? 'Current location'),
                      trailing: TextButton(onPressed: () => setState(() => _changeLocation = true), child: const Text('Change')),
                    )
                  else
                    LocationPicker(showArea: true, onChanged: (l) => _loc = l),
                  const SizedBox(height: 8),
                  OutlinedButton.icon(onPressed: _useMyLocation, icon: Icon(_lat == null ? Icons.my_location : Icons.check_circle_outline), label: Text(_lat == null ? 'Use my current location (for "near me")' : 'Precise location saved')),
                  if (_error != null && fe.isEmpty) Padding(padding: const EdgeInsets.only(top: 12), child: Text(_error!.message, style: TextStyle(color: t.colorScheme.error))),
                  const SizedBox(height: 24),
                  FilledButton(onPressed: _saving ? null : () => _save(draft: false), child: _saving ? const SizedBox(height: 22, width: 22, child: CircularProgressIndicator(strokeWidth: 2.5)) : Text(_isEdit && !_wasDraft ? 'Save changes' : 'Publish')),
                  if (!_isEdit || _wasDraft) ...[const SizedBox(height: 8), OutlinedButton(onPressed: _saving ? null : () => _save(draft: true), child: const Text('Save as draft'))],
                ]),
              ),
            ),
    );
  }
}

class _AddTile extends StatelessWidget {
  const _AddTile({required this.icon, required this.label, required this.onTap});
  final IconData icon;
  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(right: 8),
      child: InkWell(
        borderRadius: BorderRadius.circular(12),
        onTap: onTap,
        child: Container(
          width: 96,
          decoration: BoxDecoration(border: Border.all(color: Theme.of(context).colorScheme.outline), borderRadius: BorderRadius.circular(12)),
          child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [Icon(icon), const SizedBox(height: 4), Text(label, style: Theme.of(context).textTheme.labelSmall)]),
        ),
      ),
    );
  }
}

class _PhotoTile extends StatelessWidget {
  const _PhotoTile({required this.photo, required this.first, required this.onRemove});
  final _Photo photo;
  final bool first;
  final VoidCallback onRemove;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(right: 8),
      child: SizedBox(
        width: 96,
        child: Stack(fit: StackFit.expand, children: [
          ClipRRect(
            borderRadius: BorderRadius.circular(12),
            child: photo.bytes != null ? Image.memory(photo.bytes!, fit: BoxFit.cover) : NetImage(photo.url, fit: BoxFit.cover),
          ),
          if (photo.uploading) Container(decoration: BoxDecoration(color: Colors.black38, borderRadius: BorderRadius.circular(12)), child: const Center(child: CircularProgressIndicator(strokeWidth: 2.5))),
          if (photo.failed) Container(decoration: BoxDecoration(color: Colors.black54, borderRadius: BorderRadius.circular(12)), child: const Center(child: Icon(Icons.error_outline, color: Colors.white))),
          if (first) Positioned(left: 4, bottom: 4, child: Container(padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2), color: Colors.black54, child: const Text('Cover', style: TextStyle(color: Colors.white, fontSize: 11)))),
          Positioned(right: 0, top: 0, child: IconButton(tooltip: 'Remove photo', visualDensity: VisualDensity.compact, style: IconButton.styleFrom(backgroundColor: Colors.black54), icon: const Icon(Icons.close, size: 16, color: Colors.white), onPressed: onRemove)),
        ]),
      ),
    );
  }
}
