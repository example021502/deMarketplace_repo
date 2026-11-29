import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/widgets.dart';
import '../../models/models.dart';

/// Maps the icon names stored by the backend to Material icons.
IconData categoryIcon(String? name) => switch (name) {
  'devices' => Icons.devices_other,
  'smartphone' => Icons.smartphone,
  'laptop' => Icons.laptop_mac,
  'directions_car' => Icons.directions_car,
  'two_wheeler' => Icons.two_wheeler,
  'chair' => Icons.chair_alt,
  'kitchen' => Icons.kitchen,
  'checkroom' => Icons.checkroom,
  'home_work' => Icons.home_work,
  'construction' => Icons.construction,
  'build' => Icons.build,
  'sports_soccer' => Icons.sports_soccer,
  'menu_book' => Icons.menu_book,
  'child_care' => Icons.child_care,
  _ => Icons.category,
};

/// A picked category with the human readable path ("Phones > Smartphones").
class CategoryChoice {
  const CategoryChoice(this.id, this.path);
  final int id;
  final String path;
}

Future<CategoryChoice?> pickCategory(
  BuildContext context, {
  bool leafOnly = false,
}) {
  return showModalBottomSheet<CategoryChoice>(
    context: context,
    isScrollControlled: true,
    showDragHandle: true,
    builder: (c) => DraggableScrollableSheet(
      expand: false,
      initialChildSize: 0.8,
      maxChildSize: 0.95,
      builder: (c, scroll) =>
          _CategorySheet(scroll: scroll, leafOnly: leafOnly),
    ),
  );
}

class _CategorySheet extends ConsumerWidget {
  const _CategorySheet({required this.scroll, required this.leafOnly});
  final ScrollController scroll;
  final bool leafOnly;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final cats = ref.watch(categoriesProvider);
    return AsyncView<List<Category>>(
      value: cats,
      onRetry: () => ref.invalidate(categoriesProvider),
      builder: (list) => ListView(
        controller: scroll,
        children: [
          for (final c in list)
            if (c.children.isEmpty)
              ListTile(
                leading: Icon(categoryIcon(c.icon)),
                title: Text(c.name),
                onTap: () =>
                    Navigator.pop(context, CategoryChoice(c.id, c.name)),
              )
            else
              ExpansionTile(
                leading: Icon(categoryIcon(c.icon)),
                title: Text(c.name),
                children: [
                  if (!leafOnly)
                    ListTile(
                      contentPadding: const EdgeInsets.only(
                        left: 72,
                        right: 16,
                      ),
                      title: Text('All ${c.name}'),
                      onTap: () =>
                          Navigator.pop(context, CategoryChoice(c.id, c.name)),
                    ),
                  for (final child in c.children)
                    ListTile(
                      contentPadding: const EdgeInsets.only(
                        left: 72,
                        right: 16,
                      ),
                      title: Text(child.name),
                      onTap: () => Navigator.pop(
                        context,
                        CategoryChoice(child.id, '${c.name} > ${child.name}'),
                      ),
                    ),
                ],
              ),
        ],
      ),
    );
  }
}
