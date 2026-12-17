// Sentences and word meanings for the try-it phone on the home pages (motion.js reads window.DEMO_DATA).
// The English lines come from a cooking video; each word carries its part of speech (n noun, v verb,
// a adjective, r adverb, p pronoun, c other), the same colours the app uses. Only words listed in
// `words` open a word card. Translations exist for every site language except English.
window.DEMO_DATA = {
  lines: [
    'Toast|v and|c let|v it|p cook|v for|c a|c couple|c more|c minutes.|n',
    'And|c everything|p is|v done.|a',
    'Next|r I|p just|r add|v everything|p together.|r',
    'Strawberries,|n maple|n syrup|n and|c some|c icing|n sugar.|n',
    'It|p tastes|v so|r good.|a'
  ],
  names: {
    'zh-cn': '简体中文', 'zh-tw': '繁體中文', vi: 'Tiếng Việt', ja: '日本語', ko: '한국어', es: 'Español',
    'pt-br': 'Português', de: 'Deutsch', fr: 'Français', ru: 'Русский', id: 'Indonesia', az: 'Azərbaycan'
  },
  tags: {
    'zh-cn': 'zh-Hans', 'zh-tw': 'zh-Hant', vi: 'vi', ja: 'ja', ko: 'ko', es: 'es',
    'pt-br': 'pt-BR', de: 'de', fr: 'fr', ru: 'ru', id: 'id', az: 'az'
  },
  translations: {
    'zh-cn': ['烤一下，再多煮几分钟。', '这样就全部做好了。', '接下来我只要把所有东西混在一起。', '草莓、枫糖浆和一些糖粉。', '味道太好了。'],
    'zh-tw': ['烤一下，再多煮幾分鐘。', '這樣就全部做好了。', '接下來我只要把所有東西混在一起。', '草莓、楓糖漿和一些糖粉。', '味道太好了。'],
    vi: ['Nướng và để chín thêm vài phút nữa.', 'Và thế là xong hết rồi.', 'Tiếp theo tôi chỉ cần trộn mọi thứ lại.', 'Dâu tây, siro phong và một ít đường bột.', 'Ăn ngon lắm.'],
    ja: ['もう数分焼いて火を通します。', 'これで全部完成です。', '次に全部を混ぜ合わせるだけです。', 'イチゴ、メープルシロップ、粉砂糖。', 'とてもおいしいです。'],
    ko: ['구워서 몇 분 더 익혀 주세요.', '이제 다 됐어요.', '다음엔 모든 걸 함께 섞기만 하면 돼요.', '딸기, 메이플 시럽, 그리고 슈가 파우더 조금.', '정말 맛있어요.'],
    es: ['Tuesta y déjalo cocinar un par de minutos más.', 'Y ya está todo listo.', 'Luego solo junto todo.', 'Fresas, jarabe de arce y un poco de azúcar glas.', 'Sabe muy bien.'],
    'pt-br': ['Toste e deixe cozinhar por mais alguns minutos.', 'E está tudo pronto.', 'Depois é só juntar tudo.', 'Morangos, xarope de bordo e um pouco de açúcar de confeiteiro.', 'Fica muito gostoso.'],
    de: ['Rösten und noch ein paar Minuten garen lassen.', 'Und schon ist alles fertig.', 'Als Nächstes gebe ich einfach alles zusammen.', 'Erdbeeren, Ahornsirup und etwas Puderzucker.', 'Es schmeckt so gut.'],
    fr: ['Faites griller et laissez cuire encore quelques minutes.', 'Et tout est prêt.', 'Ensuite, je mélange simplement le tout.', 'Des fraises, du sirop d’érable et un peu de sucre glace.', 'C’est tellement bon.'],
    ru: ['Подрумяньте и дайте готовиться ещё пару минут.', 'И всё готово.', 'Дальше я просто соединяю всё вместе.', 'Клубника, кленовый сироп и немного сахарной пудры.', 'Очень вкусно.'],
    id: ['Panggang dan biarkan matang beberapa menit lagi.', 'Dan semuanya sudah jadi.', 'Selanjutnya saya tinggal mencampur semuanya.', 'Stroberi, sirup maple, dan sedikit gula halus.', 'Rasanya enak sekali.'],
    az: ['Qızardın və bir neçə dəqiqə də bişməyə qoyun.', 'Və hər şey hazırdır.', 'Sonra sadəcə hər şeyi birləşdirirəm.', 'Çiyələk, ağcaqayın şərbəti və bir az şəkər tozu.', 'Çox dadlıdır.']
  },
  // Meanings in the order of `names`: zh-cn, zh-tw, vi, ja, ko, es, pt-br, de, fr, ru, id, az.
  words: {
    toast: ['烤', '烤', 'nướng', '焼く', '굽다', 'tostar', 'tostar', 'rösten', 'griller', 'поджаривать', 'memanggang', 'qızartmaq'],
    cook: ['煮', '煮', 'nấu chín', '火を通す', '익히다', 'cocinar', 'cozinhar', 'garen', 'cuire', 'готовить', 'memasak', 'bişirmək'],
    minutes: ['分钟', '分鐘', 'phút', '分', '분', 'minutos', 'minutos', 'Minuten', 'minutes', 'минуты', 'menit', 'dəqiqələr'],
    everything: ['所有东西', '所有東西', 'mọi thứ', '全部', '모든 것', 'todo', 'tudo', 'alles', 'tout', 'всё', 'semuanya', 'hər şey'],
    done: ['做好了', '做好了', 'xong', '完成した', '다 된', 'listo', 'pronto', 'fertig', 'prêt', 'готово', 'selesai', 'hazır'],
    add: ['加入', '加入', 'thêm vào', '加える', '넣다', 'añadir', 'adicionar', 'hinzufügen', 'ajouter', 'добавлять', 'menambahkan', 'əlavə etmək'],
    together: ['一起', '一起', 'cùng nhau', '一緒に', '함께', 'juntos', 'juntos', 'zusammen', 'ensemble', 'вместе', 'bersama', 'birlikdə'],
    strawberries: ['草莓', '草莓', 'dâu tây', 'イチゴ', '딸기', 'fresas', 'morangos', 'Erdbeeren', 'fraises', 'клубника', 'stroberi', 'çiyələk'],
    syrup: ['糖浆', '糖漿', 'siro', 'シロップ', '시럽', 'jarabe', 'xarope', 'Sirup', 'sirop', 'сироп', 'sirup', 'şərbət'],
    sugar: ['糖', '糖', 'đường', '砂糖', '설탕', 'azúcar', 'açúcar', 'Zucker', 'sucre', 'сахар', 'gula', 'şəkər'],
    tastes: ['尝起来', '嘗起來', 'có vị', '味がする', '맛이 나다', 'sabe', 'tem gosto', 'schmeckt', 'a le goût', 'на вкус', 'terasa', 'dadı var'],
    good: ['好吃', '好吃', 'ngon', 'おいしい', '맛있는', 'bueno', 'gostoso', 'gut', 'bon', 'вкусный', 'enak', 'dadlı']
  }
};
