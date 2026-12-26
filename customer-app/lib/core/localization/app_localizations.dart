import 'package:flutter/material.dart';

/// Localized strings for the customer application.
///
/// Strings are held in a single class rather than generated ARB files for now;
/// this keeps the foundation lightweight while allowing the full
/// `flutter_localizations` + ARB workflow to be introduced later without
/// changing call sites.
class AppLocalizations {
  AppLocalizations(this.locale);

  final Locale locale;

  static const LocalizationsDelegate<AppLocalizations> delegate =
      _AppLocalizationsDelegate();

  static const List<Locale> supportedLocales = [
    Locale('bn'),
    Locale('en'),
  ];

  static AppLocalizations of(BuildContext context) {
    return Localizations.of<AppLocalizations>(context, AppLocalizations) ??
        AppLocalizations(const Locale('bn'));
  }

  bool get isBangla => locale.languageCode == 'bn';

  // Application
  String get appTitle => isBangla ? 'বিডি কুইকমার্ট' : 'BD QuickMart';

  // Navigation
  String get navHome => isBangla ? 'হোম' : 'Home';
  String get navProducts => isBangla ? 'পণ্য' : 'Products';
  String get navCart => isBangla ? 'কার্ট' : 'Cart';
  String get navOrders => isBangla ? 'অর্ডার' : 'Orders';
  String get navProfile => isBangla ? 'প্রোফাইল' : 'Profile';

  // Common actions
  String get retry => isBangla ? 'পুনরায় চেষ্টা করুন' : 'Retry';
  String get cancel => isBangla ? 'বাতিল' : 'Cancel';
  String get confirm => isBangla ? 'নিশ্চিত করুন' : 'Confirm';
  String get search => isBangla ? 'খুঁজুন' : 'Search';
  String get loading => isBangla ? 'লোড হচ্ছে...' : 'Loading...';

  // Home
  String get homeGreeting => isBangla ? 'স্বাগতম' : 'Welcome';
  String get homeDeliveryAddress => isBangla ? 'ডেলিভারি ঠিকানা' : 'Delivery address';
  String get homeSearchHint =>
      isBangla ? 'আপনার প্রয়োজনীয় পণ্য খুঁজুন' : 'Search for what you need';

  // Cart
  String get cartEmpty => isBangla ? 'আপনার কার্ট খালি' : 'Your cart is empty';
  String get cartTotal => isBangla ? 'সর্বমোট' : 'Total';
  String get cartCheckout => isBangla ? 'চেকআউট' : 'Checkout';

  // Orders
  String get ordersEmpty => isBangla ? 'কোনো অর্ডার নেই' : 'No orders yet';
  String get orderStatus => isBangla ? 'অর্ডারের অবস্থা' : 'Order status';

  // Errors
  String get errorGeneric =>
      isBangla ? 'কিছু একটা সমস্যা হয়েছে' : 'Something went wrong';
  String get errorNetwork =>
      isBangla ? 'ইন্টারনেট সংযোগে সমস্যা হচ্ছে' : 'Network connection problem';

  // Localization
  String get languageEnglish => 'English';
  String get languageBangla => 'বাংলা';

  // Search, filters and sorting
  String get sortLabel => isBangla ? 'সাজান' : 'Sort';
  String get sortRelevance => isBangla ? 'প্রাসঙ্গিকতা' : 'Relevance';
  String get sortNameAsc => isBangla ? 'নাম: অ → জ' : 'Name A–Z';
  String get sortPriceAsc => isBangla ? 'দাম: কম থেকে বেশি' : 'Price: low to high';
  String get sortPriceDesc => isBangla ? 'দাম: বেশি থেকে কম' : 'Price: high to low';
  String get sortNewest => isBangla ? 'নতুন আগে' : 'Newest';
  String get minPriceLabel => isBangla ? 'সর্বনিম্ন দাম' : 'Min price';
  String get maxPriceLabel => isBangla ? 'সর্বোচ্চ দাম' : 'Max price';
  String get inStockOnly => isBangla ? 'শুধু স্টকে থাকা পণ্য' : 'In stock only';
  String get applyFilters => isBangla ? 'প্রয়োগ করুন' : 'Apply';
  String get suggestionsLabel => isBangla ? 'পরামর্শ' : 'Suggestions';

  // Recommendations
  String get buyAgain => isBangla ? 'আবার কিনুন' : 'Buy again';
  String get popularNow => isBangla ? 'এখন জনপ্রিয়' : 'Popular now';
  String get frequentlyBoughtTogether =>
      isBangla ? 'সাথে প্রায়ই কেনা হয়' : 'Frequently bought together';
  String get addToCart => isBangla ? 'কার্টে যোগ করুন' : 'Add to cart';

  // AI chat assistant
  String get aiAssistant => isBangla ? 'এআই সহায়ক' : 'AI assistant';
  String get chatHint => isBangla
      ? 'পণ্য, অর্ডার বা রেসিপি সম্পর্কে জিজ্ঞাসা করুন'
      : 'Ask about products, orders or recipes';
  String get chatSend => isBangla ? 'পাঠান' : 'Send';
  String get chatTyping => isBangla ? 'সহায়ক লিখছে...' : 'Assistant is typing...';
  String get chatWelcome => isBangla
      ? 'হ্যালো! আমি পণ্য খুঁজে দিতে, অর্ডারের অবস্থা জানাতে বা রেসিপির উপকরণ খুঁজে দিতে পারি।'
      : 'Hi! I can help you find products, check your orders or suggest recipe ingredients.';
  String get chatUnavailable => isBangla
      ? 'এআই সহায়ক এখন উপলব্ধ নয়।'
      : 'AI assistant is unavailable right now.';
  String get chatRateLimited => isBangla
      ? 'অনেক বেশি বার্তা পাঠানো হয়েছে। এক মিনিট অপেক্ষা করে আবার চেষ্টা করুন।'
      : 'Too many messages. Please wait a minute and try again.';
  String get chatError => isBangla
      ? 'বার্তা পাঠানো যায়নি। আবার চেষ্টা করুন।'
      : 'Could not send the message. Please try again.';
  String get chatAddedToCart => isBangla ? 'কার্টে যোগ হয়েছে' : 'Added to cart';
  String get chatOutOfStock => isBangla ? 'স্টকে নেই' : 'Out of stock';
  String get chatViewProducts => isBangla ? 'পণ্য দেখুন' : 'View products';
  String get chatViewOrders => isBangla ? 'অর্ডার দেখুন' : 'View orders';
  String get chatTryAgain => isBangla ? 'আবার চেষ্টা করুন' : 'Try again';
  String get chatAddToCartAction => isBangla ? 'কার্টে যোগ করুন' : 'Add to cart';
}

class _AppLocalizationsDelegate extends LocalizationsDelegate<AppLocalizations> {
  const _AppLocalizationsDelegate();

  @override
  bool isSupported(Locale locale) => ['bn', 'en'].contains(locale.languageCode);

  @override
  Future<AppLocalizations> load(Locale locale) async => AppLocalizations(locale);

  @override
  bool shouldReload(_AppLocalizationsDelegate old) => false;
}
