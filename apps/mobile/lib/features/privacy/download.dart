import 'dart:io';
import 'dart:typed_data';

import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:path_provider/path_provider.dart';
import 'package:share_plus/share_plus.dart';

import '../../core/api/lifepilot_api.dart';
import '../account/recent_sign_in.dart';

final fileSharerProvider = Provider<FileSharer>((ref) => const ShareScreen());

Future<void> downloadData(BuildContext context, WidgetRef ref) async {
  final bytes = await withRecentSignIn(
    context,
    ref,
    ref.read(apiProvider).export,
  );
  if (bytes == null) return;
  await ref.read(fileSharerProvider).share(bytes, 'lifepilot-data.json');
}

abstract interface class FileSharer {
  /// Lets the user choose where to keep the file. Leaves no copy in the app.
  Future<void> share(Uint8List bytes, String name);
}

class ShareScreen implements FileSharer {
  const ShareScreen();

  @override
  Future<void> share(Uint8List bytes, String name) async {
    final folder = await _ownFolder();
    try {
      await folder.create();
      final file = File('${folder.path}/$name');
      await file.writeAsBytes(bytes, flush: true);
      await SharePlus.instance.share(
        ShareParams(files: [XFile(file.path, mimeType: 'application/json')]),
      );
    } finally {
      await deleteLeftovers();
    }
  }

  /// Also called when the app starts, in case it was closed while sharing.
  static Future<void> deleteLeftovers() async {
    final temporary = await getTemporaryDirectory();
    for (final folder in [
      await _ownFolder(),
      // The Android part of share_plus keeps its own copy here.
      Directory('${temporary.path}/share_plus'),
    ]) {
      if (folder.existsSync()) await folder.delete(recursive: true);
    }
  }

  static Future<Directory> _ownFolder() async =>
      Directory('${(await getTemporaryDirectory()).path}/download');
}
