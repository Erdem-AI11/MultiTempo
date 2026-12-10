import 'dart:io';

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

class MiniPlayerLayout extends StatelessWidget {
  const MiniPlayerLayout({super.key, required this.child});
  final Widget child;
  static const _actions = MethodChannel('multitempo/library');
  static final _updates = const EventChannel('multitempo/playback').receiveBroadcastStream();

  @override
  Widget build(BuildContext context) {
    if (!Platform.isAndroid) return child;
    return Column(children: [
      Expanded(child: child),
      StreamBuilder<dynamic>(
        stream: _updates,
        builder: (context, snapshot) {
          final state = snapshot.data;
          if (state is! Map || state['title'] == null) return const SizedBox.shrink();
          final playing = state['playing'] == true;
          return Material(
            color: Theme.of(context).colorScheme.surfaceContainerHigh,
            child: SafeArea(top: false, child: Row(children: [
              Expanded(child: ListTile(
                leading: const Icon(Icons.music_note),
                title: Text(state['title'] as String, maxLines: 1, overflow: TextOverflow.ellipsis),
                onTap: () => _actions.invokeMethod<void>('showCurrent'),
              )),
              IconButton(tooltip: playing ? 'Duraklat' : 'Oynat',
                icon: Icon(playing ? Icons.pause : Icons.play_arrow),
                onPressed: () => _actions.invokeMethod<void>('togglePlayback')),
              IconButton(tooltip: 'Sonraki parça', icon: const Icon(Icons.skip_next),
                onPressed: state['next'] == true ? () => _actions.invokeMethod<void>('nextTrack') : null),
            ])),
          );
        },
      ),
    ]);
  }
}
