import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_texts.dart';
import '../api/errors.dart';

extension Texts on BuildContext {
  AppTexts get texts => AppTexts.of(this);
}

String messageFor(AppTexts texts, Object error) => switch (error) {
  Unreachable() => texts.errorUnreachable,
  SessionEndedException() => texts.errorSessionEnded,
  ApiProblem(name: ApiProblem.tooManyRequests) => texts.errorTooMany,
  ApiProblem(name: ApiProblem.temporarilyUnavailable) => texts.errorBusy,
  _ => texts.errorGeneral,
};

void showMessage(BuildContext context, String message) {
  ScaffoldMessenger.of(context)
    ..hideCurrentSnackBar()
    ..showSnackBar(SnackBar(content: Text(message)));
}

/// One scrolling column of comfortable width, so large text and small screens always fit.
class ScreenPage extends StatelessWidget {
  const ScreenPage({required this.children, this.title, super.key});

  final String? title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: title == null ? null : AppBar(title: Text(title!)),
      body: SafeArea(
        child: Align(
          alignment: title == null ? Alignment.center : Alignment.topCenter,
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 600),
            child: SingleChildScrollView(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: children,
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class Loading extends StatelessWidget {
  const Loading({super.key});

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.all(32),
      child: Center(
        child: CircularProgressIndicator(semanticsLabel: context.texts.loading),
      ),
    );
  }
}

class ErrorMessage extends StatelessWidget {
  const ErrorMessage({required this.error, required this.onRetry, super.key});

  final Object error;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Semantics(
          liveRegion: true,
          child: Text(messageFor(context.texts, error)),
        ),
        const SizedBox(height: 16),
        FilledButton(onPressed: onRetry, child: Text(context.texts.tryAgain)),
      ],
    );
  }
}

/// Shows loaded data, or a way forward. Data that is already visible stays during a reload.
class AsyncContent<T> extends StatelessWidget {
  const AsyncContent({
    required this.value,
    required this.onRetry,
    required this.builder,
    super.key,
  });

  final AsyncValue<T> value;
  final VoidCallback onRetry;
  final Widget Function(T) builder;

  @override
  Widget build(BuildContext context) {
    return value.when(
      skipLoadingOnReload: !value.hasError,
      skipLoadingOnRefresh: !value.hasError,
      data: builder,
      error: (error, _) => ErrorMessage(error: error, onRetry: onRetry),
      loading: () => const Loading(),
    );
  }
}

/// A button for work that takes time. It cannot be pressed twice, and it reports failures.
class ActionButton extends StatefulWidget {
  const ActionButton({
    required this.label,
    required this.onPressed,
    this.outlined = false,
    this.dangerous = false,
    super.key,
  });

  final String label;
  final Future<void> Function()? onPressed;
  final bool outlined;
  final bool dangerous;

  @override
  State<ActionButton> createState() => _ActionButtonState();
}

class _ActionButtonState extends State<ActionButton> {
  bool _busy = false;

  Future<void> _run() async {
    setState(() => _busy = true);
    try {
      await widget.onPressed!();
    } on Object catch (error) {
      // An ended session has its own screen.
      if (mounted && error is! SessionEndedException) {
        showMessage(context, messageFor(context.texts, error));
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    final onPressed = _busy || widget.onPressed == null ? null : _run;
    final child = _busy
        ? SizedBox.square(
            dimension: 20,
            child: CircularProgressIndicator(
              strokeWidth: 2,
              semanticsLabel: context.texts.loading,
            ),
          )
        : Text(widget.label, textAlign: TextAlign.center);
    if (widget.outlined) {
      return OutlinedButton(onPressed: onPressed, child: child);
    }
    return FilledButton(
      onPressed: onPressed,
      style: widget.dangerous
          ? FilledButton.styleFrom(
              backgroundColor: colors.error,
              foregroundColor: colors.onError,
            )
          : null,
      child: child,
    );
  }
}

class SectionTitle extends StatelessWidget {
  const SectionTitle(this.text, {super.key});

  final String text;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(top: 24, bottom: 8),
      child: Semantics(
        header: true,
        child: Text(text, style: Theme.of(context).textTheme.titleMedium),
      ),
    );
  }
}

Future<bool> confirm(
  BuildContext context, {
  required String title,
  required String text,
  required String action,
}) async =>
    await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        scrollable: true,
        title: Text(title),
        content: Text(text),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: Text(context.texts.cancel),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, true),
            child: Text(action),
          ),
        ],
      ),
    ) ??
    false;
