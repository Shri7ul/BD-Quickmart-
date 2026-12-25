import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../../../core/localization/app_localizations.dart';
import '../../../core/localization/locale_controller.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/app_scaffold.dart';
import '../../auth/state/auth_controller.dart';

/// Customer profile and settings screen (Goal 02).
///
/// Shows the signed-in operator and wires the previously inert sign-out action
/// to [AuthController.logout], which revokes the refresh-token family first.
class ProfileScreen extends StatelessWidget {
  const ProfileScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final AppLocalizations l10n = AppLocalizations.of(context);
    final AuthController auth = context.watch<AuthController>();
    final LocaleController localeController = context.watch<LocaleController>();
    final user = auth.user;

    return AppScaffold(
      title: l10n.navProfile,
      body: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Card(
            child: ListTile(
              leading: const CircleAvatar(
                backgroundColor: AppTheme.primaryLight,
                child: Icon(Icons.person, color: AppTheme.primary),
              ),
              title: Text(user?.fullName ?? 'Customer'),
              subtitle: Text(user?.email ?? ''),
            ),
          ),
          const SizedBox(height: AppTheme.spacing),
          if (user != null)
            Card(
              child: ListTile(
                leading: const Icon(Icons.badge_outlined),
                title: const Text('Account'),
                subtitle: Text('${user.role} · ${user.status}'),
              ),
            ),
          const SizedBox(height: AppTheme.spacing * 3),
          Text(
            l10n.isBangla ? 'ভাষা' : 'Language',
            style: Theme.of(context).textTheme.titleMedium,
          ),
          const SizedBox(height: AppTheme.spacing),
          Card(
            child: RadioGroup<String>(
              groupValue: localeController.locale.languageCode,
              onChanged: (String? value) {
                if (value != null) {
                  context.read<LocaleController>().setLanguageCode(value);
                }
              },
              child: const Column(
                children: [
                  RadioListTile<String>(
                    value: 'bn',
                    title: Text('বাংলা'),
                  ),
                  RadioListTile<String>(
                    value: 'en',
                    title: Text('English'),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: AppTheme.spacing * 3),
          OutlinedButton.icon(
            onPressed: () => context.read<AuthController>().logout(),
            icon: const Icon(Icons.logout),
            label: const Text('Sign out'),
          ),
        ],
      ),
    );
  }
}
