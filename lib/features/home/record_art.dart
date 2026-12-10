import 'dart:math' as math;
import 'package:material_ui/material_ui.dart';
import '../../app/theme.dart';

class RecordArt extends StatelessWidget {
  const RecordArt({super.key});

  @override
  Widget build(BuildContext context) => ExcludeSemantics(
    child: ClipRRect(
      borderRadius: BorderRadius.circular(22),
      child: AspectRatio(
        aspectRatio: 2.05,
        child: CustomPaint(painter: _RecordPainter()),
      ),
    ),
  );
}

class _RecordPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final bounds = Offset.zero & size;
    canvas.drawRect(bounds, Paint()..shader = const LinearGradient(
      colors: [Color(0xFF56351C), Color(0xFFAC7840), Color(0xFFDEAB6C)],
    ).createShader(bounds));
    final center = Offset(size.width * 0.72, size.height * 0.62);
    final radius = size.height * 0.87;
    final disc = Rect.fromCircle(center: center, radius: radius);
    canvas.drawCircle(center, radius, Paint()..shader = const SweepGradient(
      colors: [Color(0xFF181817), Color(0xFF5A574E), Color(0xFF171818),
        Color(0xFF393933), Color(0xFF151515), Color(0xFF181817)],
    ).createShader(disc));
    final groove = Paint()..style = PaintingStyle.stroke..strokeWidth = 0.7
      ..color = const Color(0x556F6D62);
    for (var ring = 9; ring < 30; ring++) {
      canvas.drawCircle(center, radius * ring / 30, groove);
    }
    canvas.drawCircle(center, radius * 0.28, Paint()..color = amber);
    canvas.drawArc(Rect.fromCircle(center: center, radius: radius * 0.19),
      math.pi * 0.1, math.pi * 1.3, false, Paint()..style = PaintingStyle.stroke
        ..strokeWidth = 2..color = const Color(0xFFA86D30));
    canvas.drawCircle(center, radius * 0.033, Paint()..color = canvasColor);
  }

  @override
  bool shouldRepaint(_RecordPainter oldDelegate) => false;
}
