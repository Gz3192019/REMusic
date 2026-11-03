import 'package:flutter_test/flutter_test.dart';
import 'package:remusic/data/art/net_art_source.dart';

void main() {
  group('标题匹配（联网搜封面的过滤）', () {
    test('完全一致', () {
      expect(NetArtSource.titleMatches('晴天', '晴天'), isTrue);
    });

    test('大小写不敏感', () {
      expect(NetArtSource.titleMatches('Lemon', 'lemon'), isTrue);
    });

    test('忽略括号内容（Live/伴奏）', () {
      expect(NetArtSource.titleMatches('晴天 (Live)', '晴天'), isTrue);
      expect(NetArtSource.titleMatches('晴天（伴奏）', '晴天'), isTrue);
    });

    test('忽略歌手后缀', () {
      expect(NetArtSource.titleMatches('晴天 - 周杰伦', '晴天'), isTrue);
      expect(NetArtSource.titleMatches('Lemon - 米津玄師', 'Lemon'), isTrue);
    });

    test('明显不同的歌不匹配', () {
      expect(NetArtSource.titleMatches('七里香', '晴天'), isFalse);
      expect(NetArtSource.titleMatches('晴天', '七里香'), isFalse);
    });

    test('空标题不匹配', () {
      expect(NetArtSource.titleMatches('', '晴天'), isFalse);
      expect(NetArtSource.titleMatches('晴天', ''), isFalse);
    });
  });

  group('归一化', () {
    test('去括号、空格、标点', () {
      expect(NetArtSource.normalizeTitle(' 晴天 (Live) '), '晴天');
      expect(NetArtSource.normalizeTitle('晴天 - 周杰伦'), '晴天周杰伦');
    });
  });
}
