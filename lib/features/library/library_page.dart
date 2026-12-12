import 'dart:async';
import 'dart:io';

import 'package:flutter/foundation.dart' show defaultTargetPlatform, TargetPlatform;
import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

class LibraryPage extends StatefulWidget {
  const LibraryPage({super.key});

  @override
  State<LibraryPage> createState() => _LibraryPageState();
}

class _LibraryPageState extends State<LibraryPage> with WidgetsBindingObserver {
  static const channel = MethodChannel('multitempo/library');
  final tracks = <Map<dynamic, dynamic>>[];
  final searchController = TextEditingController();
  String query = '';
  String? error;
  bool busy = false;
  bool more = false;
  bool loading = false;
  int generation = 0;
  Timer? debounce;

  @override
  void initState() {
    super.initState();
    if (defaultTargetPlatform == TargetPlatform.android) {
      WidgetsBinding.instance.addObserver(this);
      collections("read");
    }
  }

  @override
  void dispose() {
    searchController.dispose();
    debounce?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  String scope = 'all';
  String sort = 'title';
  Map<String, String> lists = {};
  static const sections = {'all': 'Şarkılar', 'favorites': 'Favoriler', 'history': 'Son dinlenenler'};
  static const orders = {'title': 'Şarkı adı', 'artist': 'Sanatçı', 'duration': 'Süre · uzun önce'};

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed && !busy && !loading) load();
  }

  Future<void> collections(String action, {String? name, String? track, String? target, String? order}) async {
    if (busy) return;
    setState(() { busy = true; error = null; });
    try {
      final data = await channel.invokeMapMethod<String, dynamic>('collections', {
        'action': action, 'name': name, 'track': track, 'id': int.tryParse(target ?? scope), 'sort': order,
      });
      if (!mounted || data == null) return;
      setState(() {
        lists = Map<String, String>.from(data['lists'] as Map);
        sort = data['sort'] as String;
        if (action == 'create') scope = lists.keys.firstWhere((id) => lists[id] == name, orElse: () => 'all');
        if (!sections.containsKey(scope) && !lists.containsKey(scope)) scope = 'all';
      });
      await load();
    } on PlatformException catch (e) {
      if (mounted) setState(() => error = e.message);
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> editList({bool rename = false}) async {
    String value = rename ? lists[scope]! : '';
    final name = await showDialog<String>(context: context, builder: (dialog) => AlertDialog(
      title: Text(rename ? 'Liste adını değiştir' : 'Yeni çalma listesi'),
      content: TextFormField(initialValue: value, autofocus: true, maxLength: 80,
        decoration: const InputDecoration(labelText: 'Liste adı'), onChanged: (text) => value = text),
      actions: [
        TextButton(onPressed: () => Navigator.pop(dialog), child: const Text('Vazgeç')),
        FilledButton(onPressed: () {
          if (value.trim().isNotEmpty) Navigator.pop(dialog, value.trim());
        }, child: const Text('Kaydet')),
      ],
    ));
    if (mounted && name != null) await collections(rename ? 'rename' : 'create', name: name);
  }

  Future<void> confirmRemoval() async {
    final history = scope == 'history';
    final approved = await showDialog<bool>(context: context, builder: (dialog) => AlertDialog(
      title: Text(history ? 'Dinleme geçmişi temizlensin mi?' : '“${lists[scope]}” listesi silinsin mi?'),
      actions: [
        TextButton(onPressed: () => Navigator.pop(dialog, false), child: const Text('Vazgeç')),
        TextButton(onPressed: () => Navigator.pop(dialog, true), child: Text(history ? 'Temizle' : 'Sil')),
      ],
    ));
    if (mounted && approved == true) await collections(history ? 'clear' : 'delete');
  }

  Future<void> load({bool append = false}) async {
    final token = ++generation;
    setState(() => loading = true);
    try {
      final rows = await channel.invokeListMethod<dynamic>(
        'list', {'scope': scope, 'sort': sort, 'query': query, 'offset': append ? tracks.length : 0},
      );
      if (!mounted || token != generation) return;
      setState(() {
        if (!append) tracks.clear();
        tracks.addAll((rows ?? []).cast<Map<dynamic, dynamic>>());
        more = rows?.length == 100;
      });
    } on PlatformException catch (e) {
      if (mounted && token == generation) setState(() => error = e.message);
    } finally {
      if (mounted && token == generation) setState(() => loading = false);
    }
  }

  Future<void> change(String action) async {
    if (busy) return;
    setState(() { busy = true; error = null; });
    try {
      final report = await channel.invokeMapMethod<String, dynamic>(action);
      if (!mounted || report == null) return;
      final count = report['songs'] as int;
      final failures = report['failures'] as int;
      final summary = count == 1 && report['title'] != null
          ? 'Kütüphanede · ${report['title']}'
          : '$count şarkı tarandı.';
      final warnings = <String>[
        if (failures > 0) "${report['warning']} ($failures sorun)",
        if (report['temporary'] == true)
          'Erişim geçici. Uygulamayı yeniden açınca kaynağı tekrar seçmen gerekebilir.',
      ];
      if (count > 0 && action != 'refresh') {
        debounce?.cancel();
        searchController.clear();
        setState(() {
          scope = 'all';
          query = '';
          tracks.clear();
          more = false;
        });
      }
      if (count == 0 && failures == 0 && action == 'folder') {
        warnings.add('Bu klasörde ses dosyası bulunamadı. Müzik dosyalarının bulunduğu alt klasörü seç.');
      }
      if (warnings.isNotEmpty) {
        setState(() => error = [if (count > 0) summary, ...warnings].join('\n'));
      }
      await load();
      if (mounted && warnings.isEmpty && error == null) {
        ScaffoldMessenger.of(context)
          ..hideCurrentSnackBar()
          ..showSnackBar(SnackBar(content: Text(summary, maxLines: 2, overflow: TextOverflow.ellipsis)));
      }
    } on PlatformException catch (e) {
      if (mounted) setState(() => error = e.message ?? 'İşlem tamamlanamadı.');
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final android = defaultTargetPlatform == TargetPlatform.android;
    return Scaffold(
      appBar: AppBar(title: const Text('Kütüphane'), actions: [
        if (android) IconButton(tooltip: 'Kaynakları yeniden tara',
          onPressed: busy ? null : () => change('refresh'), icon: const Icon(Icons.refresh)),
      ]),
      body: SafeArea(child: CustomScrollView(slivers: [
        SliverToBoxAdapter(child: Padding(padding: const EdgeInsets.all(20),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            if (android) ...[
              DropdownButton<String>(
                isExpanded: true, value: scope,
                items: {...sections, ...lists}.entries.map((entry) => DropdownMenuItem<String>(
                  value: entry.key, child: Text(entry.value, overflow: TextOverflow.ellipsis))).toList(),
                onChanged: busy ? null : (value) {
                  if (value == null) return;
                  setState(() { scope = value; error = null; tracks.clear(); more = false; });
                  load();
                },
              ),
              Wrap(crossAxisAlignment: WrapCrossAlignment.center, children: [
                TextButton.icon(onPressed: busy ? null : () => editList(),
                  icon: const Icon(Icons.playlist_add), label: const Text('Yeni liste')),
                if (lists.containsKey(scope))
                  IconButton(tooltip: 'Adını değiştir', onPressed: busy ? null : () => editList(rename: true),
                    icon: const Icon(Icons.edit)),
                if (lists.containsKey(scope) || scope == 'history')
                  IconButton(tooltip: scope == 'history' ? 'Geçmişi temizle' : 'Listeyi sil',
                    onPressed: busy ? null : confirmRemoval, icon: const Icon(Icons.delete_outline)),
                if (scope != 'history')
                  PopupMenuButton<String>(tooltip: 'Sırala', initialValue: sort, enabled: !busy,
                    icon: const Icon(Icons.sort), onSelected: (value) => collections('sort', order: value),
                    itemBuilder: (_) => orders.entries.map((e) => PopupMenuItem<String>(
                      value: e.key, child: Text(e.value))).toList()),
              ]),
            ] else Text('Şarkılar', style: Theme.of(context).textTheme.headlineLarge),
            const SizedBox(height: 16),
            if (android) ...[
              Wrap(spacing: 10, runSpacing: 8, children: [
                FilledButton.icon(onPressed: busy ? null : () => change('singleFile'),
                  icon: const Icon(Icons.add), label: const Text('Tek şarkı ekle')),
                OutlinedButton.icon(onPressed: busy ? null : () => change('files'),
                  icon: const Icon(Icons.audio_file), label: const Text('Birden fazla seç')),
                OutlinedButton.icon(onPressed: busy ? null : () => change('folder'),
                  icon: const Icon(Icons.folder_open), label: const Text('Klasör seç')),
              ]),
              const SizedBox(height: 8),
              const Text('İndirilenler için bir alt klasör seç veya dosyaları tek tek ekle.'),
              const SizedBox(height: 16),
              TextField(enabled: !busy, controller: searchController, decoration: const InputDecoration(labelText: 'Şarkı, sanatçı veya albüm ara',
                prefixIcon: Icon(Icons.search)), onChanged: (value) {
                  ++generation;
                  error = null;
                  setState(() { query = value.trim(); more = false; loading = true; });
                  debounce?.cancel();
                  debounce = Timer(const Duration(milliseconds: 200), load);
                }),
            ],
            if (busy || loading) const Padding(padding: EdgeInsets.only(top: 16), child: LinearProgressIndicator()),
            if (error != null) Padding(padding: const EdgeInsets.only(top: 12), child: Text(error!)),
            if (!loading && tracks.isEmpty) ...[
              const SizedBox(height: 22),
              Text(query.isEmpty ? 'Henüz şarkı yok' : 'Eşleşen şarkı bulunamadı.',
                style: Theme.of(context).textTheme.titleLarge),
              if (query.isEmpty && scope == 'all') Text(android ? 'Tek şarkı ekle veya bir klasör seç.' :
                'Dosya ve klasör ekleme Android sürümünde kullanılabilir.'),
            ],
          ]))),
        SliverList(delegate: SliverChildBuilderDelegate((context, i) {
          final track = tracks[i];
          final cover = track['cover'] as String?;
          final artist = track['artist'] as String?;
          final ms = int.tryParse(track['duration']?.toString() ?? '');
          const fallback = Icon(Icons.music_note);
          return ListTile(
            onTap: busy || loading || track['uri'] == null ? null : () async {
              try {
                await channel.invokeMethod<void>('openPlayer', {
                  'uri': track['uri'], 'title': track['title'], 'artist': artist, 'query': query, 'scope': scope, 'sort': sort,
                });
              } on PlatformException catch (e) {
                if (mounted) setState(() => error = e.message);
              }
            },
            leading: SizedBox.square(dimension: 44, child: cover == null ? fallback :
              Image.file(File(cover), fit: BoxFit.cover, errorBuilder: (_, _, _) => fallback)),
            title: Text(track['title'] as String),
            subtitle: Text([artist ?? 'Bilinmeyen sanatçı', if (track['album'] != null) track['album'],
              if (track['available'] == false) 'Dosya bulunamadı'].join(' · ')),
            trailing: Row(mainAxisSize: MainAxisSize.min, children: [
              if (ms != null) Text('${ms ~/ 60000}:${((ms ~/ 1000) % 60).toString().padLeft(2, '0')}'),
              PopupMenuButton<String>(
                enabled: !busy && !loading,
                icon: Icon(track['favorite'] == true ? Icons.favorite : Icons.more_vert),
                tooltip: 'Parça seçenekleri',
                onSelected: (action) {
                  final id = track['id'] as String;
                  if (action == 'favorite' || action == 'remove') {
                    collections(action, track: id);
                  } else {
                    collections('add', track: id, target: action);
                  }
                },
                itemBuilder: (_) => [
                  PopupMenuItem(value: 'favorite', child: Text(track['favorite'] == true
                    ? 'Favorilerden çıkar' : 'Favorilere ekle')),
                  if (lists.containsKey(scope))
                    const PopupMenuItem(value: 'remove', child: Text('Bu listeden çıkar')),
                  for (final entry in lists.entries)
                    if (entry.key != scope) PopupMenuItem(value: entry.key,
                      child: Text('Listeye ekle · ${entry.value}')),
                ],
              ),
            ]),
          );
        }, childCount: tracks.length)),
        if (more) SliverToBoxAdapter(child: TextButton(onPressed: busy || loading ? null : () => load(append: true),
          child: const Text('Daha fazla göster'))),
      ])),
    );
  }
}
