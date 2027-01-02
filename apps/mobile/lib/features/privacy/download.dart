import 'dart:typed_data';

import 'package:file_picker/file_picker.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api/lifepilot_api.dart';
import '../../core/ui/widgets.dart';
import '../account/recent_sign_in.dart';

final fileSaverProvider = Provider<FileSaver>((ref) => const SaveScreen());

Future<void> downloadData(BuildContext context, WidgetRef ref) async {
  final bytes = await withRecentSignIn(
    context,
    ref,
    ref.read(apiProvider).export,
  );
  if (bytes == null) return;
  final saved = await ref
      .read(fileSaverProvider)
      .save(bytes, 'lifepilot-data.json');
  if (saved && context.mounted) {
    showMessage(context, context.texts.privacyDownloadSaved);
  }
}

abstract interface class FileSaver {
  /// Lets the user choose where to keep the file. Leaves no copy in the app.
  ///
  /// False if the user closed the screen.
  Future<bool> save(Uint8List bytes, String name);
}

/// The phone's own screen for saving a file. Unlike the share screen, every phone has a place to
/// save to.
class SaveScreen implements FileSaver {
  const SaveScreen();

  @override
  Future<bool> save(Uint8List bytes, String name) async {
    try {
      final place = await FilePicker.saveFile(
        fileName: name,
        bytes: bytes,
        mimeType: 'application/json',
      );
      return place != null;
    } finally {
      // iOS saves through a temporary copy. Android writes directly.
      await FilePicker.clearTemporaryFiles();
    }
  }
}
