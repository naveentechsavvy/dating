import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/widgets/api_error.dart';
import '../../../core/widgets/form_section.dart';
import '../../../core/widgets/state_views.dart';
import '../application/profile_providers.dart';
import '../data/profile_models.dart';

/// Choose up to 3 prompts and answer them. Prompts give people something to start a conversation with.
class PromptsScreen extends ConsumerStatefulWidget {
  const PromptsScreen({super.key});

  static const maxPrompts = 3;

  @override
  ConsumerState<PromptsScreen> createState() => _PromptsScreenState();
}

class _Draft {
  _Draft(this.promptId, this.prompt, String answer) : answer = TextEditingController(text: answer);

  final int promptId;
  final String prompt;
  final TextEditingController answer;
}

class _PromptsScreenState extends ConsumerState<PromptsScreen> {
  List<_Draft>? _drafts;
  bool _saving = false;

  @override
  void dispose() {
    for (final d in _drafts ?? const <_Draft>[]) {
      d.answer.dispose();
    }
    super.dispose();
  }

  Future<void> _add(List<Prompt> catalog) async {
    final taken = _drafts!.map((d) => d.promptId).toSet();
    final choice = await showModalBottomSheet<Prompt>(
      context: context,
      showDragHandle: true,
      isScrollControlled: true,
      builder: (context) => SafeArea(
        child: ConstrainedBox(
          constraints: BoxConstraints(maxHeight: MediaQuery.sizeOf(context).height * 0.75),
          child: ListView(
            shrinkWrap: true,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(AppSpacing.xl, 0, AppSpacing.xl, AppSpacing.sm),
                child: Text('Choose a prompt', style: Theme.of(context).textTheme.titleLarge),
              ),
              for (final p in catalog.where((p) => !taken.contains(p.id)))
                ListTile(
                  title: Text(p.text),
                  subtitle: p.category == null ? null : Text(p.category!),
                  trailing: const Icon(Icons.add_rounded),
                  onTap: () => Navigator.pop(context, p),
                ),
            ],
          ),
        ),
      ),
    );
    if (choice != null) setState(() => _drafts!.add(_Draft(choice.id, choice.text, '')));
  }

  void _remove(_Draft draft) {
    setState(() => _drafts!.remove(draft));
    draft.answer.dispose();
  }

  Future<void> _save() async {
    setState(() => _saving = true);
    try {
      await ref.read(myProfileProvider.notifier).updatePrompts([
        for (final d in _drafts!) (promptId: d.promptId, answer: d.answer.text.trim()),
      ]);
      if (mounted) context.pop();
    } catch (e) {
      if (mounted) showErrorSnackBar(context, e);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final profile = ref.watch(myProfileProvider).value;
    final catalog = ref.watch(promptCatalogProvider);
    if (profile != null) {
      _drafts ??= [for (final p in profile.prompts) _Draft(p.promptId, p.prompt, p.answer)];
    }
    final drafts = _drafts;
    final text = Theme.of(context).textTheme;
    final canSave = drafts != null && drafts.every((d) => d.answer.text.trim().isNotEmpty) && !_saving;
    return Scaffold(
      appBar: AppBar(title: const Text('Prompts')),
      body: switch ((drafts, catalog)) {
        (final List<_Draft> drafts, AsyncData(value: final prompts)) => SafeArea(
          child: ListView(
            padding: const EdgeInsets.all(AppSpacing.xl),
            children: [
              Row(
                children: [
                  const IconBadge(icon: Icons.format_quote_rounded, size: 48),
                  const SizedBox(width: AppSpacing.lg),
                  Expanded(
                    child: Text(
                      'Answer up to ${PromptsScreen.maxPrompts} prompts. '
                      'People can like an answer and reply to it, which makes starting a chat easy.',
                      style: text.bodyMedium?.copyWith(color: context.colors.inkMuted),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: AppSpacing.xl),
              for (final d in drafts) ...[
                FormSection(
                  title: d.prompt,
                  trailing: IconButton(
                    tooltip: 'Remove prompt',
                    onPressed: () => _remove(d),
                    icon: const Icon(Icons.close_rounded),
                  ),
                  child: TextField(
                    controller: d.answer,
                    maxLength: 300,
                    minLines: 2,
                    maxLines: 5,
                    textCapitalization: TextCapitalization.sentences,
                    decoration: const InputDecoration(hintText: 'Your answer'),
                    onChanged: (_) => setState(() {}),
                  ),
                ),
                const SizedBox(height: AppSpacing.md),
              ],
              if (drafts.length < PromptsScreen.maxPrompts)
                OutlinedButton.icon(
                  onPressed: () => _add(prompts),
                  style: OutlinedButton.styleFrom(minimumSize: const Size.fromHeight(48)),
                  icon: const Icon(Icons.add_rounded),
                  label: Text(drafts.isEmpty ? 'Add a prompt' : 'Add another prompt'),
                ),
              const SizedBox(height: AppSpacing.xl),
              FilledButton(
                onPressed: canSave ? _save : null,
                style: FilledButton.styleFrom(minimumSize: const Size.fromHeight(52)),
                child: Text(_saving ? 'Saving…' : 'Save'),
              ),
            ],
          ),
        ),
        (_, AsyncError(:final error)) => ErrorView(
          title: "Couldn't load prompts",
          message: errorMessage(error),
          onRetry: () => ref.invalidate(promptCatalogProvider),
        ),
        _ => const LoadingView(),
      },
    );
  }
}
