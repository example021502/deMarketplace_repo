import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../core/providers.dart';
import '../core/widgets.dart';
import '../features/common/category_picker.dart';
import '../models/models.dart';

/// Bottom navigation: Home | Categories | Sell | Messages | Account. "Sell" opens the listing form instead of a tab.
class AppShell extends ConsumerWidget {
  const AppShell({super.key, required this.shell});
  final StatefulNavigationShell shell;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final unread = ref.watch(unreadMessagesProvider).value ?? 0;
    // destinations 0,1,(sell),2,3 -> branch indexes 0,1,2,3
    final selected = shell.currentIndex < 2 ? shell.currentIndex : shell.currentIndex + 1;
    return Scaffold(
      body: shell,
      bottomNavigationBar: NavigationBar(
        selectedIndex: selected,
        onDestinationSelected: (i) {
          if (i == 2) {
            context.push('/listing/new');
            return;
          }
          final branch = i < 2 ? i : i - 1;
          if (branch == 2) ref.invalidate(unreadMessagesProvider);
          shell.goBranch(branch, initialLocation: branch == shell.currentIndex);
        },
        destinations: [
          const NavigationDestination(icon: Icon(Icons.home_outlined), selectedIcon: Icon(Icons.home), label: 'Home'),
          const NavigationDestination(icon: Icon(Icons.grid_view_outlined), selectedIcon: Icon(Icons.grid_view), label: 'Categories'),
          NavigationDestination(icon: Icon(Icons.add_circle, size: 36, color: Theme.of(context).colorScheme.primary), label: 'Sell'),
          NavigationDestination(icon: Badge(isLabelVisible: unread > 0, label: Text('$unread'), child: const Icon(Icons.chat_bubble_outline)), selectedIcon: const Icon(Icons.chat_bubble), label: 'Messages'),
          const NavigationDestination(icon: Icon(Icons.person_outline), selectedIcon: Icon(Icons.person), label: 'Account'),
        ],
      ),
    );
  }
}

class CategoriesScreen extends ConsumerWidget {
  const CategoriesScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final cats = ref.watch(categoriesProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Categories')),
      body: AsyncView<List<Category>>(
        value: cats,
        onRetry: () => ref.invalidate(categoriesProvider),
        builder: (list) => ListView(children: [
          for (final c in list)
            ExpansionTile(
              leading: Icon(categoryIcon(c.icon)),
              title: Text(c.name),
              shape: const Border(),
              children: [
                ListTile(contentPadding: const EdgeInsets.only(left: 72, right: 16), title: Text('All ${c.name}'), onTap: () => context.push('/category/${c.id}', extra: c.name)),
                for (final child in c.children) ListTile(contentPadding: const EdgeInsets.only(left: 72, right: 16), title: Text(child.name), onTap: () => context.push('/category/${child.id}', extra: child.name)),
              ],
            ),
        ]),
      ),
    );
  }
}

class SplashScreen extends StatelessWidget {
  const SplashScreen({super.key});
  @override
  Widget build(BuildContext context) => Scaffold(body: Center(child: Column(mainAxisSize: MainAxisSize.min, children: [Icon(Icons.storefront_rounded, size: 72, color: Theme.of(context).colorScheme.primary), const SizedBox(height: 16), const CircularProgressIndicator()])));
}
