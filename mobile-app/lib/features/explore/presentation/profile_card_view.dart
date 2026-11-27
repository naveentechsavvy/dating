import 'package:flutter/material.dart';

import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../profile/data/profile_models.dart';
import '../../profile/presentation/widgets/profile_photo.dart';
import '../data/explore_models.dart';

/// What a like is about: one photo, one prompt, or (both null) the whole profile.
class LikeTarget {
  const LikeTarget.photo(String this.photoId) : promptId = null, label = 'Liking their photo';

  LikeTarget.prompt(PromptAnswer prompt)
    : photoId = null,
      promptId = prompt.promptId,
      label = 'Replying to “${prompt.prompt}”';

  final String? photoId;
  final int? promptId;

  /// Shown in the like sheet.
  final String label;
}

/// Everything about another person: photos, basics, why they're a good match, prompts and interests.
/// Scrolls on its own; place action buttons outside it.
class ProfileCardView extends StatelessWidget {
  const ProfileCardView({super.key, required this.card, this.header, this.deckMode = false, this.onLikeItem});

  final ProfileCard card;

  /// Optional banner above the photos (e.g. "They liked you").
  final Widget? header;

  /// In the swipe deck, horizontal drags swipe the card, so photos change by tapping their left or right side.
  final bool deckMode;

  /// When set, photos and prompts get a heart button to like that part (with a comment).
  final void Function(LikeTarget target)? onLikeItem;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    final location = [card.city, card.distance].whereType<String>().join(' · ');
    final like = card.like;
    return ListView(
      padding: const EdgeInsets.fromLTRB(AppSpacing.lg, AppSpacing.sm, AppSpacing.lg, AppSpacing.xl),
      children: [
        ?header,
        if (like != null && (like.superLike || like.comment != null)) ...[
          _LikeBanner(name: card.displayName, like: like),
          const SizedBox(height: AppSpacing.md),
        ],
        _PhotoPager(card: card, tapToChange: deckMode, onLikeItem: onLikeItem),
        const SizedBox(height: AppSpacing.lg),
        Row(
          children: [
            Flexible(child: Text(card.title, style: text.headlineMedium)),
            if (card.verified) ...[
              const SizedBox(width: AppSpacing.sm),
              Tooltip(
                message: 'Verified',
                child: Icon(Icons.verified_rounded, color: context.colors.verified),
              ),
            ],
          ],
        ),
        if (location.isNotEmpty) Text(location, style: text.bodyLarge?.copyWith(color: context.colors.inkMuted)),
        if (card.activity != null) ...[
          const SizedBox(height: AppSpacing.xs),
          Row(
            children: [
              Icon(Icons.circle, size: 10, color: context.colors.success),
              const SizedBox(width: AppSpacing.xs),
              Text(card.activity!, style: text.labelMedium?.copyWith(color: context.colors.success)),
            ],
          ),
        ],
        const SizedBox(height: AppSpacing.lg),
        _CompatibilityPanel(compatibility: card.compatibility),
        if (card.bio != null) ...[const SizedBox(height: AppSpacing.lg), Text(card.bio!, style: text.bodyLarge)],
        const SizedBox(height: AppSpacing.lg),
        Wrap(
          spacing: AppSpacing.sm,
          runSpacing: AppSpacing.sm,
          children: [
            if (card.relationshipGoal != null)
              _Fact(icon: Icons.favorite_border_rounded, label: 'Looking for: ${card.relationshipGoal!.label}'),
            if (card.profession != null) _Fact(icon: Icons.work_outline_rounded, label: card.profession!),
            if (card.education != null) _Fact(icon: Icons.school_outlined, label: card.education!),
          ],
        ),
        for (final prompt in card.prompts) ...[
          const SizedBox(height: AppSpacing.md),
          PromptCard(prompt: prompt, onLike: onLikeItem == null ? null : () => onLikeItem!(LikeTarget.prompt(prompt))),
        ],
        if (card.interests.isNotEmpty) ...[
          const SizedBox(height: AppSpacing.lg),
          Text('Interests', style: text.titleMedium),
          const SizedBox(height: AppSpacing.sm),
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.sm,
            children: [
              for (final i in card.interests)
                Chip(
                  label: Text(i.name),
                  avatar: i.shared ? Icon(Icons.check_rounded, size: 16, color: context.colors.primary) : null,
                  backgroundColor: i.shared ? context.colors.primarySoft : null,
                ),
            ],
          ),
        ],
      ],
    );
  }
}

/// "Super Liked you" and/or the comment they sent with their like.
class _LikeBanner extends StatelessWidget {
  const _LikeBanner({required this.name, required this.like});

  final String name;
  final LikeInfo like;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    final color = like.superLike ? context.colors.verified : context.colors.primary;
    return Container(
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(AppRadius.md),
        border: Border.all(color: color.withValues(alpha: 0.3)),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(like.superLike ? Icons.star_rounded : Icons.favorite_rounded, color: color),
          const SizedBox(width: AppSpacing.sm),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  like.superLike ? '$name Super Liked you' : like.context ?? '$name liked you',
                  style: text.titleSmall?.copyWith(color: color),
                ),
                if (like.superLike && like.context != null)
                  Text(like.context!, style: text.bodySmall?.copyWith(color: context.colors.inkMuted)),
                if (like.comment != null) ...[
                  const SizedBox(height: AppSpacing.xs),
                  Text('“${like.comment}”', style: text.bodyLarge),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// One answered prompt, optionally with a heart to like it.
class PromptCard extends StatelessWidget {
  const PromptCard({super.key, required this.prompt, this.onLike});

  final PromptAnswer prompt;
  final VoidCallback? onLike;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return Container(
      padding: const EdgeInsets.fromLTRB(AppSpacing.lg, AppSpacing.lg, AppSpacing.sm, AppSpacing.lg),
      decoration: BoxDecoration(
        color: context.colors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        border: Border.all(color: context.colors.border),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.end,
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(prompt.prompt, style: text.labelLarge?.copyWith(color: context.colors.inkMuted)),
                const SizedBox(height: AppSpacing.sm),
                Text(prompt.answer, style: text.titleLarge?.copyWith(fontWeight: FontWeight.w600)),
              ],
            ),
          ),
          if (onLike != null)
            IconButton.outlined(
              tooltip: 'Like this answer',
              onPressed: onLike,
              icon: Icon(Icons.favorite_border_rounded, color: context.colors.primary),
            ),
        ],
      ),
    );
  }
}

class _PhotoPager extends StatefulWidget {
  const _PhotoPager({required this.card, required this.tapToChange, required this.onLikeItem});

  final ProfileCard card;
  final bool tapToChange;
  final void Function(LikeTarget target)? onLikeItem;

  @override
  State<_PhotoPager> createState() => _PhotoPagerState();
}

class _PhotoPagerState extends State<_PhotoPager> {
  final _controller = PageController();
  int _page = 0;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _step(int delta) {
    final next = (_page + delta).clamp(0, widget.card.photos.length - 1);
    if (next != _page) _controller.jumpToPage(next);
  }

  @override
  Widget build(BuildContext context) {
    final photos = widget.card.photos;
    return ClipRRect(
      borderRadius: BorderRadius.circular(AppRadius.lg),
      child: AspectRatio(
        aspectRatio: 4 / 5,
        child: photos.isEmpty
            ? ColoredBox(
                color: context.colors.surfaceMuted,
                child: Center(child: Icon(Icons.person_outline_rounded, size: 64, color: context.colors.inkSubtle)),
              )
            : Stack(
                fit: StackFit.expand,
                children: [
                  PageView.builder(
                    controller: _controller,
                    physics: widget.tapToChange ? const NeverScrollableScrollPhysics() : null,
                    itemCount: photos.length,
                    onPageChanged: (i) => setState(() => _page = i),
                    itemBuilder: (_, i) => ProfilePhotoImage(url: photos[i].url),
                  ),
                  if (widget.tapToChange && photos.length > 1)
                    Row(
                      children: [
                        Expanded(
                          child: GestureDetector(behavior: HitTestBehavior.translucent, onTap: () => _step(-1)),
                        ),
                        Expanded(
                          child: GestureDetector(behavior: HitTestBehavior.translucent, onTap: () => _step(1)),
                        ),
                      ],
                    ),
                  if (photos.length > 1)
                    Positioned(
                      top: AppSpacing.sm,
                      left: AppSpacing.sm,
                      right: AppSpacing.sm,
                      child: Row(
                        children: [
                          for (var i = 0; i < photos.length; i++)
                            Expanded(
                              child: Container(
                                height: 3,
                                margin: const EdgeInsets.symmetric(horizontal: 2),
                                decoration: BoxDecoration(
                                  color: i == _page ? Colors.white : Colors.white54,
                                  borderRadius: BorderRadius.circular(2),
                                ),
                              ),
                            ),
                        ],
                      ),
                    ),
                  if (widget.onLikeItem != null)
                    Positioned(
                      right: AppSpacing.md,
                      bottom: AppSpacing.md,
                      child: IconButton.filled(
                        tooltip: 'Like this photo',
                        style: IconButton.styleFrom(
                          backgroundColor: Colors.white,
                          foregroundColor: context.colors.primary,
                        ),
                        onPressed: () => widget.onLikeItem!(LikeTarget.photo(photos[_page].id)),
                        icon: const Icon(Icons.favorite_border_rounded),
                      ),
                    ),
                ],
              ),
      ),
    );
  }
}

class _CompatibilityPanel extends StatelessWidget {
  const _CompatibilityPanel({required this.compatibility});

  final Compatibility compatibility;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return Container(
      padding: const EdgeInsets.all(AppSpacing.lg),
      decoration: BoxDecoration(color: context.colors.primarySoft, borderRadius: BorderRadius.circular(AppRadius.md)),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('${compatibility.score}% compatible', style: text.titleMedium?.copyWith(color: context.colors.primary)),
          for (final reason in compatibility.reasons)
            Padding(
              padding: const EdgeInsets.only(top: AppSpacing.xs),
              child: Text('• $reason', style: text.bodyMedium),
            ),
        ],
      ),
    );
  }
}

class _Fact extends StatelessWidget {
  const _Fact({required this.icon, required this.label});

  final IconData icon;
  final String label;

  @override
  Widget build(BuildContext context) => Chip(avatar: Icon(icon, size: 18), label: Text(label));
}

/// Shown when a like creates a match.
Future<void> showMatchDialog(BuildContext context, ProfileCard card) {
  return showDialog<void>(
    context: context,
    builder: (context) => AlertDialog(
      icon: Icon(Icons.favorite_rounded, color: context.colors.primary, size: 40),
      title: const Text("It's a match!"),
      content: Text(
        'You and ${card.displayName} like each other. You can find them in Matches.',
        textAlign: TextAlign.center,
      ),
      actions: [FilledButton(onPressed: () => Navigator.pop(context), child: const Text('Keep browsing'))],
    ),
  );
}
