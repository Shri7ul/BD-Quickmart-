import 'package:flutter/material.dart';

import '../storage/key_value_store.dart';

/// Owns the app language (Bangla or English) and persists the choice.
///
/// The selected language code is stored in [KeyValueStore] (non-sensitive
/// settings) so it survives an app restart. Defaults to Bangla.
class LocaleController extends ChangeNotifier {
  LocaleController(this._store);

  static const String storageKey = 'app_locale';
  static const String bangla = 'bn';
  static const String english = 'en';
  static const List<String> supportedLanguageCodes = <String>[bangla, english];

  final KeyValueStore _store;
  Locale _locale = const Locale(bangla);

  Locale get locale => _locale;
  bool get isBangla => _locale.languageCode == bangla;

  /// Restores the persisted language, if any.
  Future<void> load() async {
    final String? saved = await _store.read(storageKey);
    if (saved != null && supportedLanguageCodes.contains(saved)) {
      _locale = Locale(saved);
      notifyListeners();
    }
  }

  /// Switches the app locale and persists the choice.
  Future<void> setLanguageCode(String languageCode) async {
    if (!supportedLanguageCodes.contains(languageCode) ||
        languageCode == _locale.languageCode) {
      return;
    }
    _locale = Locale(languageCode);
    await _store.write(storageKey, languageCode);
    notifyListeners();
  }
}
