import 'package:flutter/material.dart';

import '../network/api_exception.dart';

/// A message that is safe to show for any error thrown by a repository.
String errorMessage(Object error) => error is ApiException ? error.message : 'Something went wrong. Please try again.';

/// Field-level message from the server (e.g. for `password`), if any.
String? fieldError(Object? error, String field) => error is ApiException ? error.fieldErrors[field] : null;

void showErrorSnackBar(BuildContext context, Object error) {
  ScaffoldMessenger.of(context)
    ..hideCurrentSnackBar()
    ..showSnackBar(SnackBar(content: Text(errorMessage(error))));
}

/// Inline error banner for forms.
class FormErrorBanner extends StatelessWidget {
  const FormErrorBanner({super.key, required this.message});

  final String message;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(color: scheme.errorContainer, borderRadius: BorderRadius.circular(12)),
      child: Row(
        children: [
          Icon(Icons.error_outline_rounded, color: scheme.error, size: 20),
          const SizedBox(width: 8),
          Expanded(
            child: Text(message, style: TextStyle(color: scheme.onErrorContainer)),
          ),
        ],
      ),
    );
  }
}
