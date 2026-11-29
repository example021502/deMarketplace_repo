import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/network/api_exception.dart';
import '../../core/providers.dart';
import '../../core/widgets.dart';
import '../common/location_picker.dart';

// ------------------------------------------------------------------ validators

final _emailRe = RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]+$');
final _passwordRe = RegExp(r'^(?=.*[A-Za-z])(?=.*\d).{8,72}$');
const passwordHint = 'At least 8 characters with a letter and a number';

String? validatePassword(String? v) => (v == null || !_passwordRe.hasMatch(v)) ? passwordHint : null;

// ------------------------------------------------------------------ welcome

class WelcomeScreen extends StatelessWidget {
  const WelcomeScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context);
    return Scaffold(
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 480),
            child: Padding(
              padding: const EdgeInsets.all(24),
              child: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                Icon(Icons.storefront_rounded, size: 88, color: t.colorScheme.primary, semanticLabel: 'deMarket logo'),
                const SizedBox(height: 16),
                Text('deMarket', textAlign: TextAlign.center, style: t.textTheme.displaySmall?.copyWith(fontWeight: FontWeight.w800, color: t.colorScheme.primary)),
                const SizedBox(height: 8),
                Text('Buy and sell anything, safely, close to home.', textAlign: TextAlign.center, style: t.textTheme.titleMedium),
                const SizedBox(height: 48),
                FilledButton(onPressed: () => context.push('/register'), child: const Text('Create an account')),
                const SizedBox(height: 12),
                OutlinedButton(onPressed: () => context.push('/login'), child: const Text('Sign in')),
                const SizedBox(height: 12),
                TextButton(onPressed: () => context.go('/home'), child: const Text('Continue as guest')),
              ]),
            ),
          ),
        ),
      ),
    );
  }
}

// ------------------------------------------------------------------ login

class LoginScreen extends ConsumerStatefulWidget {
  const LoginScreen({super.key, this.redirect});
  final String? redirect;

  @override
  ConsumerState<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends ConsumerState<LoginScreen> {
  final _form = GlobalKey<FormState>();
  final _id = TextEditingController();
  final _pw = TextEditingController();
  bool _hide = true;
  ApiException? _error;

  @override
  void dispose() {
    _id.dispose();
    _pw.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (!_form.currentState!.validate()) return;
    setState(() => _error = null);
    try {
      await ref.read(sessionProvider.notifier).login(_id.text.trim(), _pw.text);
      if (mounted) context.go(widget.redirect ?? '/home');
    } catch (e) {
      final err = ApiException.from(e);
      if (err.code == 'ACCOUNT_NOT_VERIFIED' && mounted) {
        context.push('/verify', extra: {'identifier': _id.text.trim(), 'channel': _id.text.contains('@') ? 'email' : 'phone'});
        return;
      }
      if (mounted) setState(() => _error = err);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Sign in')),
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(24),
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 440),
              child: Form(
                key: _form,
                child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                  TextFormField(
                    controller: _id,
                    keyboardType: TextInputType.emailAddress,
                    autofillHints: const [AutofillHints.username],
                    textInputAction: TextInputAction.next,
                    decoration: const InputDecoration(labelText: 'E-mail or phone number', prefixIcon: Icon(Icons.person_outline)),
                    validator: (v) => (v == null || v.trim().isEmpty) ? 'Enter your e-mail or phone number' : null,
                  ),
                  const SizedBox(height: 16),
                  TextFormField(
                    controller: _pw,
                    obscureText: _hide,
                    autofillHints: const [AutofillHints.password],
                    onFieldSubmitted: (_) => _submit(),
                    decoration: InputDecoration(
                      labelText: 'Password',
                      prefixIcon: const Icon(Icons.lock_outline),
                      suffixIcon: IconButton(tooltip: _hide ? 'Show password' : 'Hide password', icon: Icon(_hide ? Icons.visibility : Icons.visibility_off), onPressed: () => setState(() => _hide = !_hide)),
                    ),
                    validator: (v) => (v == null || v.isEmpty) ? 'Enter your password' : null,
                  ),
                  if (_error != null) Padding(padding: const EdgeInsets.only(top: 12), child: Text(_error!.message, style: TextStyle(color: Theme.of(context).colorScheme.error))),
                  const SizedBox(height: 24),
                  BusyButton(label: 'Sign in', onPressed: _submit),
                  TextButton(onPressed: () => context.push('/forgot-password'), child: const Text('Forgot password?')),
                  const Divider(height: 32),
                  OutlinedButton(onPressed: () => context.pushReplacement('/register'), child: const Text('Create an account')),
                ]),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

// ------------------------------------------------------------------ register

class RegisterScreen extends ConsumerStatefulWidget {
  const RegisterScreen({super.key});

  @override
  ConsumerState<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends ConsumerState<RegisterScreen> {
  final _form = GlobalKey<FormState>();
  final _first = TextEditingController();
  final _last = TextEditingController();
  final _email = TextEditingController();
  final _phone = TextEditingController();
  final _pw = TextEditingController();
  final _business = TextEditingController();
  String _type = 'INDIVIDUAL';
  LocationSelection _loc = const LocationSelection();
  bool _hide = true;
  bool _accepted = false;
  ApiException? _error;

  @override
  void dispose() {
    for (final c in [_first, _last, _email, _phone, _pw, _business]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _submit() async {
    final valid = _form.currentState!.validate();
    if (!valid) return;
    if (!_accepted) {
      showInfo(context, 'Please accept the terms to continue.');
      return;
    }
    setState(() => _error = null);
    final email = _email.text.trim();
    final phone = _phone.text.trim();
    try {
      await ref.read(apiProvider).register({
        'firstName': _first.text.trim(),
        'lastName': _last.text.trim(),
        if (email.isNotEmpty) 'email': email,
        if (phone.isNotEmpty) 'phoneNumber': phone,
        'password': _pw.text,
        'accountType': _type,
        'countryId': _loc.countryId,
        if (_loc.cityId != null) 'cityId': _loc.cityId,
        if (_type == 'BUSINESS') 'businessName': _business.text.trim(),
      });
      if (!mounted) return;
      context.go('/verify', extra: {'identifier': phone.isNotEmpty ? phone : email, 'channel': phone.isNotEmpty ? 'phone' : 'email'});
    } catch (e) {
      if (mounted) setState(() => _error = ApiException.from(e));
    }
  }

  @override
  Widget build(BuildContext context) {
    final fe = _error?.fieldErrors ?? const {};
    return Scaffold(
      appBar: AppBar(title: const Text('Create account')),
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(24),
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 480),
              child: Form(
                key: _form,
                child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                  SegmentedButton<String>(
                    segments: const [
                      ButtonSegment(value: 'INDIVIDUAL', label: Text('Individual'), icon: Icon(Icons.person)),
                      ButtonSegment(value: 'BUSINESS', label: Text('Business'), icon: Icon(Icons.store)),
                    ],
                    selected: {_type},
                    onSelectionChanged: (s) => setState(() => _type = s.first),
                  ),
                  const SizedBox(height: 16),
                  Row(children: [
                    Expanded(child: TextFormField(controller: _first, textCapitalization: TextCapitalization.words, decoration: InputDecoration(labelText: 'First name', errorText: fe['firstName']), validator: (v) => (v == null || v.trim().isEmpty) ? 'Required' : null)),
                    const SizedBox(width: 12),
                    Expanded(child: TextFormField(controller: _last, textCapitalization: TextCapitalization.words, decoration: InputDecoration(labelText: 'Last name', errorText: fe['lastName']), validator: (v) => (v == null || v.trim().isEmpty) ? 'Required' : null)),
                  ]),
                  if (_type == 'BUSINESS') ...[
                    const SizedBox(height: 12),
                    TextFormField(controller: _business, decoration: const InputDecoration(labelText: 'Business name'), validator: (v) => (v == null || v.trim().isEmpty) ? 'Enter your business name' : null),
                  ],
                  const SizedBox(height: 12),
                  TextFormField(
                    controller: _phone,
                    keyboardType: TextInputType.phone,
                    inputFormatters: [FilteringTextInputFormatter.allow(RegExp(r'[0-9+ ()-]'))],
                    decoration: InputDecoration(labelText: 'Phone number', hintText: '0771234567', prefixIcon: const Icon(Icons.phone_outlined), errorText: fe['phoneNumber']),
                  ),
                  const SizedBox(height: 12),
                  TextFormField(
                    controller: _email,
                    keyboardType: TextInputType.emailAddress,
                    decoration: InputDecoration(labelText: 'E-mail', prefixIcon: const Icon(Icons.mail_outline), errorText: fe['email']),
                    validator: (v) {
                      final e = v?.trim() ?? '';
                      if (e.isEmpty && _phone.text.trim().isEmpty) return 'Enter a phone number or an e-mail';
                      if (e.isNotEmpty && !_emailRe.hasMatch(e)) return 'Enter a valid e-mail address';
                      return null;
                    },
                  ),
                  const SizedBox(height: 12),
                  TextFormField(
                    controller: _pw,
                    obscureText: _hide,
                    autofillHints: const [AutofillHints.newPassword],
                    decoration: InputDecoration(
                      labelText: 'Password',
                      helperText: passwordHint,
                      errorText: fe['password'],
                      suffixIcon: IconButton(tooltip: _hide ? 'Show password' : 'Hide password', icon: Icon(_hide ? Icons.visibility : Icons.visibility_off), onPressed: () => setState(() => _hide = !_hide)),
                    ),
                    validator: validatePassword,
                  ),
                  const SizedBox(height: 12),
                  LocationPicker(onChanged: (l) => _loc = l),
                  const SizedBox(height: 8),
                  CheckboxListTile(
                    value: _accepted,
                    contentPadding: EdgeInsets.zero,
                    controlAffinity: ListTileControlAffinity.leading,
                    onChanged: (v) => setState(() => _accepted = v ?? false),
                    title: const Text('I agree to the Terms of Use and Privacy Policy'),
                  ),
                  if (_error != null && fe.isEmpty) Text(_error!.message, style: TextStyle(color: Theme.of(context).colorScheme.error)),
                  const SizedBox(height: 12),
                  BusyButton(label: 'Create account', onPressed: _submit),
                  TextButton(onPressed: () => context.pushReplacement('/login'), child: const Text('I already have an account')),
                ]),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

// ------------------------------------------------------------------ verify OTP

class VerifyScreen extends ConsumerStatefulWidget {
  const VerifyScreen({super.key, required this.identifier, required this.channel});
  final String identifier;
  final String channel; // 'phone' | 'email'

  @override
  ConsumerState<VerifyScreen> createState() => _VerifyScreenState();
}

class _VerifyScreenState extends ConsumerState<VerifyScreen> {
  final _code = TextEditingController();
  ApiException? _error;
  bool _resent = false;

  @override
  void dispose() {
    _code.dispose();
    super.dispose();
  }

  Future<void> _verify() async {
    if (_code.text.trim().length < 4) {
      setState(() => _error = ApiException('Enter the code we sent you.'));
      return;
    }
    setState(() => _error = null);
    try {
      await ref.read(apiProvider).verify(widget.channel, widget.identifier, _code.text.trim());
      if (!mounted) return;
      showInfo(context, 'Verified - you can sign in now.');
      context.go('/login');
    } catch (e) {
      if (mounted) setState(() => _error = ApiException.from(e));
    }
  }

  Future<void> _resend() async {
    try {
      await ref.read(apiProvider).resendCode(widget.identifier);
      if (mounted) {
        setState(() => _resent = true);
        showInfo(context, 'A new code is on its way.');
      }
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: const Text('Verify your account')),
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(24),
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 440),
              child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                Icon(widget.channel == 'email' ? Icons.mark_email_read_outlined : Icons.sms_outlined, size: 64, color: t.colorScheme.primary),
                const SizedBox(height: 16),
                Text('Enter the code we sent to ${widget.identifier}', textAlign: TextAlign.center, style: t.textTheme.titleMedium),
                const SizedBox(height: 24),
                TextField(
                  controller: _code,
                  autofocus: true,
                  keyboardType: TextInputType.number,
                  textAlign: TextAlign.center,
                  maxLength: 8,
                  style: t.textTheme.headlineMedium?.copyWith(letterSpacing: 8),
                  inputFormatters: [FilteringTextInputFormatter.digitsOnly],
                  autofillHints: const [AutofillHints.oneTimeCode],
                  onSubmitted: (_) => _verify(),
                  decoration: InputDecoration(counterText: '', errorText: _error?.message),
                ),
                const SizedBox(height: 16),
                BusyButton(label: 'Verify', onPressed: _verify),
                TextButton(onPressed: _resend, child: Text(_resent ? 'Send the code again' : 'Resend code')),
              ]),
            ),
          ),
        ),
      ),
    );
  }
}

// ------------------------------------------------------------------ forgot / reset password

class ForgotPasswordScreen extends ConsumerStatefulWidget {
  const ForgotPasswordScreen({super.key});

  @override
  ConsumerState<ForgotPasswordScreen> createState() => _ForgotPasswordScreenState();
}

class _ForgotPasswordScreenState extends ConsumerState<ForgotPasswordScreen> {
  final _id = TextEditingController();
  final _code = TextEditingController();
  final _pw = TextEditingController();
  final _form = GlobalKey<FormState>();
  bool _sent = false;

  @override
  void dispose() {
    _id.dispose();
    _code.dispose();
    _pw.dispose();
    super.dispose();
  }

  Future<void> _send() async {
    if (_id.text.trim().isEmpty) {
      showInfo(context, 'Enter your e-mail or phone number.');
      return;
    }
    try {
      await ref.read(apiProvider).forgotPassword(_id.text.trim());
      if (mounted) setState(() => _sent = true);
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  Future<void> _reset() async {
    if (!_form.currentState!.validate()) return;
    try {
      await ref.read(apiProvider).resetPassword(_id.text.trim(), _code.text.trim(), _pw.text);
      if (!mounted) return;
      showInfo(context, 'Password changed. Please sign in.');
      context.go('/login');
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Reset password')),
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(24),
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 440),
              child: Form(
                key: _form,
                child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                  Text(_sent ? 'If an account exists, we sent a code. Enter it with your new password.' : 'Enter the e-mail or phone number of your account and we will send you a code.'),
                  const SizedBox(height: 16),
                  TextFormField(controller: _id, enabled: !_sent, decoration: const InputDecoration(labelText: 'E-mail or phone number')),
                  if (_sent) ...[
                    const SizedBox(height: 12),
                    TextFormField(controller: _code, keyboardType: TextInputType.number, decoration: const InputDecoration(labelText: 'Code'), validator: (v) => (v == null || v.trim().length < 4) ? 'Enter the code' : null),
                    const SizedBox(height: 12),
                    TextFormField(controller: _pw, obscureText: true, decoration: const InputDecoration(labelText: 'New password', helperText: passwordHint), validator: validatePassword),
                  ],
                  const SizedBox(height: 24),
                  BusyButton(label: _sent ? 'Change password' : 'Send code', onPressed: _sent ? _reset : _send),
                ]),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
