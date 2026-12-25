"""Builds the food lists of the app.

    python make_foods.py <ifct.csv> <assets folder> [<INDB.xlsx> <recipes.xlsx> <folder with openpyxl>]

foods.json   raw foods, and home dishes worked out from the recipes below. Safe to publish.
dishes.json  textbook dishes of the Indian Nutrient Databank. It states no licence, so git ignores this file;
             the app works without it.

ifct.csv is https://cdn.jsdelivr.net/npm/@ifct2017/compositions/index.csv (Indian Food Composition Tables 2017).
INDB.xlsx and recipes.xlsx are in https://github.com/lindsayjaacks/Indian-Nutrient-Databank-INDB-

The recipes are ordinary home portions written for this app, not measured ones. Oil in fried food is the amount
that stays in it. Spices, salt and water are left out.
"""
import csv, json, re, sys

IFCT, US, UK, HOME, BOOK, LABEL = 'IFCT', 'USDA', 'UK', 'HOME', 'INDB', 'LABEL'

rows = list(csv.reader(open(sys.argv[1], encoding='utf-8')))
head = [c.split(';')[-1].strip() for c in rows[0]]
col = {k: head.index(k) for k in ('code', 'enerc', 'protcnt', 'choavldf', 'fatce')}
ifct = {r[col['code']]: r for r in rows[1:]}

# key: (name, other names, group, IFCT code or (source, kcal, protein, carbs, fat), [[unit, grams]...])
ING = {
    # flours and grains
    'atta': ('Wheat flour (atta)', 'gahu pith kanik', 'Raw', 'A019', []),
    'jowar': ('Jowar flour', 'jwari sorghum pith', 'Raw', 'A005', []),
    'bajra': ('Bajra flour', 'bajri pearl millet pith', 'Raw', 'A003', []),
    'ragi': ('Ragi flour', 'nachni finger millet pith', 'Raw', 'A010', []),
    'rice': ('Rice, uncooked', 'tandul chawal', 'Raw', 'A015', []),
    'brownrice': ('Brown rice, uncooked', 'tandul', 'Raw', 'A013', []),
    'poha': ('Poha, dry flakes', 'pohe', 'Raw', 'A011', []),
    'murmura': ('Murmura, puffed rice', 'kurmure churmure', 'Raw', 'A012', []),
    'rava': ('Rava / suji, dry', 'semolina', 'Raw', 'A022', []),
    'maida': ('Maida', 'white flour', 'Raw', 'A018', []),
    'shevai': ('Shevai, dry', 'vermicelli semiya', 'Raw', 'A023', []),
    'maize': ('Makka, dry corn', 'maize', 'Raw', 'A006', []),
    'oats': ('Oats, dry', '', 'Raw', (UK, 381, 10.9, 70.7, 8.1), [['small bowl', 40]]),
    'sago': ('Sabudana, dry', 'sago', 'Raw', (UK, 355, 0.2, 94.0, 0.2), []),
    # dals and beans, dry
    'toor': ('Toor dal, dry', 'tur arhar', 'Raw', 'B021', []),
    'moong': ('Moong dal, dry', 'mug', 'Raw', 'B010', []),
    'moongw': ('Moong whole, dry', 'mug sprouts', 'Raw', 'B011', []),
    'besan': ('Chana dal / besan, dry', 'harbhara dal gram flour', 'Raw', 'B001', []),
    'chana': ('Chana whole, dry', 'harbhara chickpea chole', 'Raw', 'B002', []),
    'urad': ('Urad dal, dry', 'udid', 'Raw', 'B003', []),
    'uradw': ('Urad whole, dry', 'udid', 'Raw', 'B004', []),
    'masoor': ('Masoor dal, dry', 'masur lentil', 'Raw', 'B013', []),
    'matki': ('Matki, dry', 'moth bean', 'Raw', 'B016', []),
    'rajma': ('Rajma, dry', 'kidney bean', 'Raw', 'B020', []),
    'peasdry': ('Vatana, dry peas', 'white peas', 'Raw', 'B017', []),
    'chawli': ('Chawli, dry', 'lobia cowpea', 'Raw', 'B006', []),
    'kulith': ('Kulith, dry', 'horse gram hulga', 'Raw', 'B012', []),
    'val': ('Val, dry', 'pavta field bean', 'Raw', 'B009', []),
    'soybean': ('Soybean, dry', 'soyabean', 'Raw', 'B025', []),
    'soya': ('Soya chunks, dry', 'soyabean wadi nutrela', 'Protein', (LABEL, 345, 52, 33, 0.5), [['small bowl', 30]]),
    'whey': ('Whey protein powder', 'supplement shake', 'Protein', (LABEL, 400, 78, 8, 6), [['scoop', 30]]),
    # vegetables
    'potato': ('Potato, raw', 'batata aloo', 'Vegetable', 'F006', [['medium', 100]]),
    'sweetpotato': ('Sweet potato, raw', 'ratale', 'Vegetable', 'F013', [['medium', 130]]),
    'onion': ('Onion, raw', 'kanda pyaz', 'Vegetable', 'G017', [['medium', 80]]),
    'tomato': ('Tomato', 'tamatar', 'Vegetable', 'D076', [['medium', 80]]),
    'bhindi': ('Bhendi, raw', 'okra bhindi', 'Vegetable', 'D056', []),
    'brinjal': ('Vangi, raw', 'brinjal baingan eggplant', 'Vegetable', 'D031', []),
    'cauli': ('Cauliflower, raw', 'phool flower gobi', 'Vegetable', 'D036', []),
    'cabbage': ('Cabbage, raw', 'kobi patta gobi', 'Vegetable', 'C015', []),
    'spinach': ('Palak, raw', 'spinach', 'Vegetable', 'C033', []),
    'methi': ('Methi leaves, raw', 'fenugreek', 'Vegetable', 'C020', []),
    'ambadi': ('Ambadi leaves, raw', 'gogu', 'Vegetable', 'C022', []),
    'chawlai': ('Chawlai / rajgira leaves, raw', 'amaranth math', 'Vegetable', 'C002', []),
    'alu': ('Alu leaves, raw', 'colocasia arbi patra', 'Vegetable', 'C018', []),
    'capsicum': ('Capsicum, raw', 'dhobli shimla mirchi', 'Vegetable', 'D033', []),
    'gavar': ('Gavar, raw', 'cluster beans', 'Vegetable', 'D039', []),
    'karela': ('Karle, raw', 'karela bitter gourd', 'Vegetable', 'D004', []),
    'dudhi': ('Dudhi, raw', 'lauki bhopla bottle gourd', 'Vegetable', 'D007', []),
    'dodka': ('Dodka, raw', 'turai ridge gourd', 'Vegetable', 'D068', []),
    'tondli': ('Tondli, raw', 'kovai ivy gourd', 'Vegetable', 'D055', []),
    'beans': ('Farasbi, raw', 'french beans', 'Vegetable', 'D049', []),
    'pumpkin': ('Lal bhopla, raw', 'pumpkin kaddu', 'Vegetable', 'D066', []),
    'suran': ('Suran, raw', 'yam', 'Vegetable', 'F017', []),
    'arbi': ('Alkudi, raw', 'arbi colocasia', 'Vegetable', 'F004', []),
    'shevga': ('Shevga, raw', 'drumstick', 'Vegetable', 'D046', []),
    'padwal': ('Padwal, raw', 'snake gourd', 'Vegetable', 'D070', []),
    'peas': ('Green peas', 'matar vatana', 'Vegetable', 'D061', []),
    'carrot': ('Carrot', 'gajar', 'Vegetable', 'F003', [['medium', 60]]),
    'beet': ('Beetroot', 'beet', 'Vegetable', 'F001', [['medium', 80]]),
    'cucumber': ('Cucumber', 'kakdi kheera', 'Vegetable', 'D043', [['medium', 150]]),
    'radish': ('Radish', 'mula mooli', 'Vegetable', 'F010', []),
    'corn': ('Sweet corn', 'makka kanis bhutta', 'Vegetable', 'D008', [['cob', 100]]),
    'mushroom': ('Mushroom, raw', 'alambi', 'Vegetable', 'J001', []),
    'coriander': ('Coriander leaves', 'kothimbir dhania', 'Vegetable', 'G009', []),
    'garlic': ('Garlic', 'lasun', 'Vegetable', 'G011', []),
    'ginger': ('Ginger', 'ale adrak', 'Vegetable', 'G014', []),
    'chilli': ('Green chilli', 'mirchi', 'Vegetable', 'G008', []),
    'rawmango': ('Raw mango', 'kairi', 'Vegetable', 'D057', []),
    # nuts, fats, sugar
    'coconut': ('Coconut, fresh', 'naral khobra', 'Nuts & oil', 'H007', []),
    'drycoco': ('Coconut, dry', 'suke khobre', 'Nuts & oil', 'H006', []),
    'peanut': ('Peanuts', 'shengdane groundnut', 'Nuts & oil', 'H012', [['handful', 30]]),
    'til': ('Til, sesame', '', 'Nuts & oil', 'H011', [['teaspoon', 3]]),
    'almond': ('Almonds', 'badam', 'Nuts & oil', 'H001', [['piece', 1.2]]),
    'cashew': ('Cashews', 'kaju', 'Nuts & oil', 'H005', [['piece', 1.5]]),
    'walnut': ('Walnuts', 'akrod', 'Nuts & oil', 'H021', [['half', 2]]),
    'pista': ('Pistachios', 'pista', 'Nuts & oil', 'H018', []),
    'poppy': ('Khas khas', 'poppy seeds', 'Nuts & oil', 'G032', []),
    'mustard': ('Mustard seeds', 'mohri', 'Nuts & oil', 'H013', []),
    'dates': ('Dates', 'khajur', 'Nuts & oil', 'E019', [['piece', 8]]),
    'raisin': ('Raisins', 'manuka kishmish', 'Nuts & oil', 'E058', []),
    'pbutter': ('Peanut butter', '', 'Nuts & oil', (UK, 607, 22.8, 13.1, 51.8), [['tablespoon', 16]]),
    'oil': ('Cooking oil, any', 'tel', 'Nuts & oil', (IFCT, 900, 0, 0, 100), [['teaspoon', 5], ['tablespoon', 14]]),
    'ghee': ('Ghee', 'tup', 'Nuts & oil', (IFCT, 900, 0, 0, 100), [['teaspoon', 5], ['tablespoon', 14]]),
    'butter': ('Butter', 'loni makkhan', 'Nuts & oil', (UK, 744, 0.6, 0.6, 82.2), [['teaspoon', 5]]),
    'sugar': ('Sugar', 'sakhar chini', 'Sweet', (UK, 394, 0, 100, 0), [['teaspoon', 4]]),
    'jaggery': ('Jaggery', 'gul gud', 'Sweet', 'I001', [['small piece', 10]]),
    'honey': ('Honey', 'madh', 'Sweet', (UK, 288, 0.4, 76.4, 0), [['teaspoon', 7]]),
    # milk
    'milk': ('Cow milk', 'dudh gai', 'Milk', 'L002', [['glass', 200], ['cup', 120]]),
    'bmilk': ('Buffalo milk', 'dudh mhais', 'Milk', 'L001', [['glass', 200], ['cup', 120]]),
    'curd': ('Curd / dahi', 'yogurt', 'Milk', (UK, 79, 5.7, 7.8, 3.0), [['katori', 0]]),
    'paneer': ('Paneer', '', 'Milk', 'L003', [['cube', 15]]),
    'khoa': ('Khoa / mawa', '', 'Milk', 'L004', []),
    'cream': ('Fresh cream', 'malai', 'Milk', (UK, 193, 3.3, 2.2, 19.1), [['tablespoon', 15]]),
    'cheese': ('Cheese, processed', '', 'Milk', (UK, 297, 17.8, 5.0, 23.0), [['slice', 20]]),
    'tofu': ('Tofu', 'soya paneer', 'Protein', (UK, 73, 8.1, 0.7, 4.2), []),
    # eggs, meat, fish
    'egg': ('Egg, raw', 'anda ande', 'Egg', 'M001', [['egg', 50]]),
    'eggb': ('Boiled egg', 'ukadlele anda ande', 'Egg', 'M004', [['egg', 50]]),
    'eggw': ('Boiled egg white', 'anda pandhra', 'Egg', 'M005', [['egg white', 33]]),
    'chB': ('Chicken breast, raw', 'kombdi', 'Chicken & meat', (US, 120, 22.5, 0, 2.62), []),
    'chBb': ('Chicken breast, boiled', 'kombdi ukadlele', 'Chicken & meat', (US, 151, 28.98, 0, 3.03), []),
    'chBr': ('Chicken breast, roasted', 'kombdi grilled', 'Chicken & meat', (US, 165, 31.02, 0, 3.57), []),
    'chT': ('Chicken thigh, raw', 'kombdi', 'Chicken & meat', (US, 121, 19.7, 0, 4.12), []),
    'chTb': ('Chicken thigh, boiled', 'kombdi ukadlele', 'Chicken & meat', (US, 195, 25.0, 0, 9.79), []),
    'chL': ('Chicken leg, raw', 'kombdi tangdi drumstick', 'Chicken & meat', (US, 116, 19.4, 0, 3.71), []),
    'chLb': ('Chicken leg, boiled', 'kombdi tangdi drumstick', 'Chicken & meat', (US, 169, 27.5, 0, 5.71), []),
    'liver': ('Chicken liver, raw', 'kaleji', 'Chicken & meat', 'N005', []),
    'goat': ('Mutton (goat leg), raw', 'matan bakra', 'Chicken & meat', 'O003', []),
    'bangda': ('Bangda, raw', 'mackerel fish masa', 'Fish', 'P034', []),
    'surmai': ('Surmai, raw', 'seer king fish masa', 'Fish', 'P087', []),
    'pomfret': ('Paplet, raw', 'pomfret fish masa', 'Fish', 'P057', []),
    'bombil': ('Bombil, raw', 'bombay duck fish masa', 'Fish', 'P007', []),
    'rohu': ('Rohu, raw', 'fish masa', 'Fish', 'S006', []),
    'prawn': ('Kolambi, raw', 'prawns zinga', 'Fish', 'S009', []),
    # fruit, without skin and seeds
    'banana': ('Banana', 'keli kela', 'Fruit', 'E012', [['medium', 100]]),
    'apple': ('Apple', 'safarchand seb', 'Fruit', 'E001', [['medium', 150]]),
    'mango': ('Mango', 'amba aam kesar', 'Fruit', 'E039', [['medium', 170]]),
    'orange': ('Orange', 'santra sangtra', 'Fruit', 'E047', [['medium', 130]]),
    'mosambi': ('Mosambi', 'sweet lime', 'Fruit', 'E034', [['medium', 130]]),
    'papaya': ('Papaya', 'papai', 'Fruit', 'E049', [['katori', 0]]),
    'guava': ('Guava', 'peru', 'Fruit', 'E028', [['medium', 120]]),
    'chikoo': ('Chikoo', 'sapota', 'Fruit', 'E060', [['medium', 80]]),
    'grapes': ('Grapes', 'draksh angur', 'Fruit', 'E026', [['katori', 0]]),
    'pomegranate': ('Pomegranate', 'dalimb anar', 'Fruit', 'E055', [['katori', 0]]),
    'watermelon': ('Watermelon', 'kalingad tarbuj', 'Fruit', 'E065', [['katori', 0]]),
    'sitaphal': ('Sitaphal', 'custard apple', 'Fruit', 'E016', [['medium', 100]]),
    'pineapple': ('Pineapple', 'ananas', 'Fruit', 'E053', [['katori', 0]]),
    'jackfruit': ('Jackfruit, ripe', 'phanas', 'Fruit', 'E030', []),
    'lemon': ('Lemon juice', 'limbu nimbu', 'Fruit', 'E033', [['lemon', 25]]),
    'jamun': ('Jambhul', 'jamun', 'Fruit', 'E031', []),
    'cane': ('Sugarcane juice', 'usacha ras', 'Drink', 'I002', [['glass', 250]]),
    # bought
    'bread': ('Bread, white', 'double roti', 'Bread', (UK, 236, 8.7, 48.7, 2.1), [['slice', 28]]),
    'bbread': ('Bread, brown', '', 'Bread', (UK, 207, 7.9, 42.1, 2.0), [['slice', 28]]),
    'biscuit': ('Digestive biscuit', '', 'Snack', (UK, 463, 6.2, 65.6, 21.3), [['piece', 15]]),
}

# name | other names | group | m if Maharashtrian | unit | cooked grams of one unit | ingredients in grams for one unit
# A katori here is 150 g. The app lets the user change that size.
DISHES = """
Chapati / poli|gavhachi fulka phulka roti|Bread|m|poli|45|atta 30, oil 2
Ghadichi poli|chapati layered|Bread|m|poli|52|atta 35, oil 4
Jowar bhakri|jwari jwarichi bhakar|Bread|m|bhakri|95|jowar 60
Bajra bhakri|bajri bajrichi bhakar|Bread|m|bhakri|95|bajra 60
Rice bhakri|tandlachi bhakar|Bread|m|bhakri|95|rice 55
Nachni bhakri|ragi bhakar|Bread|m|bhakri|95|ragi 60
Thalipeeth|bhajani thalipith|Bread|m|piece|100|jowar 25, besan 12, atta 10, rice 8, onion 20, oil 6
Puran poli|puranpoli|Sweet|m|poli|110|atta 20, maida 8, besan 28, jaggery 26, ghee 5
Besan pola|dhirde chilla cheela|Bread|m|piece|90|besan 35, onion 15, tomato 10, oil 5
Ghavan|ghavane rice pancake|Bread|m|piece|85|rice 35, oil 3
Amboli|malvani dosa|Bread|m|piece|95|rice 35, urad 10, oil 3
Tandlachi ukad|rice flour|Snack|m|plate|200|rice 40, curd 40, oil 6
Plain paratha||Bread||piece|60|atta 40, oil 8
Aloo paratha|batata|Bread||piece|115|atta 45, potato 55, oil 7
Methi thepla|methi paratha|Bread||piece|45|atta 28, methi 12, curd 5, oil 4
Paneer paratha||Bread||piece|120|atta 45, paneer 40, onion 10, oil 7
Puri|poori|Bread|m|piece|20|atta 15, oil 4
Naan||Bread||piece|90|maida 60, curd 10, oil 3
Butter naan||Bread||piece|98|maida 60, curd 10, oil 3, butter 8
Bhatura||Bread||piece|75|maida 50, curd 10, oil 12
Pav|ladi pav bun|Bread|m|pav|45|bread 45
Plain dosa|dose|Bread||piece|75|rice 30, urad 10, oil 4
Masala dosa||Bread||piece|165|rice 30, urad 10, potato 70, onion 20, oil 8
Uttapam||Bread||piece|140|rice 40, urad 13, onion 25, tomato 15, oil 5
Idli||Bread||piece|45|rice 17, urad 6
Medu vada|udid vada|Snack||piece|50|urad 22, oil 8
Cooked rice|bhat plain chawal|Rice|m|katori|150|rice 50
Varan bhat with tup|dal rice ghee|Rice|m|plate|300|rice 60, toor 25, ghee 5
Masale bhat|masala bhaat|Rice|m|katori|150|rice 45, tondli 15, peas 10, coconut 3, cashew 3, oil 6
Vangi bhat|brinjal rice|Rice|m|katori|150|rice 42, brinjal 35, peanut 3, coconut 3, oil 7
Phodnicha bhat|fried rice leftover|Rice|m|katori|150|rice 48, onion 15, peanut 5, oil 6
Moong dal khichdi|mugachi khichadi|Rice|m|katori|150|rice 28, moong 14, ghee 4
Sabudana khichdi|upvas khichadi sago|Rice|m|katori|150|sago 55, peanut 17, potato 28, ghee 9
Narali bhat|coconut sweet rice|Sweet|m|katori|150|rice 40, jaggery 35, coconut 15, ghee 8
Curd rice|dahi bhat|Rice|m|katori|150|rice 32, curd 60, oil 2
Jeera rice||Rice||katori|150|rice 50, ghee 4
Veg pulao|pulav|Rice||katori|150|rice 45, peas 12, carrot 12, potato 10, oil 6
Veg biryani||Rice||katori|150|rice 42, potato 15, carrot 12, peas 10, onion 15, curd 8, oil 8
Chicken biryani||Rice||plate|300|rice 75, chT 110, onion 40, curd 25, oil 15
Mutton biryani||Rice||plate|300|rice 75, goat 110, onion 40, curd 25, oil 16
Sadha varan|plain toor dal|Dal & usal|m|katori|150|toor 25
Fodniche varan|dal fry tadka|Dal & usal|m|katori|150|toor 25, oil 4
Amti|goda masala dal|Dal & usal|m|katori|150|toor 25, jaggery 4, coconut 3, oil 4
Katachi amti|puran amti|Dal & usal|m|katori|150|besan 12, jaggery 5, coconut 4, oil 4
Pitla|pithla pitle besan|Dal & usal|m|katori|150|besan 25, onion 20, oil 6
Zunka|jhunka besan|Dal & usal|m|katori|150|besan 45, onion 35, oil 12
Kulith pitla|pithi horse gram|Dal & usal|m|katori|150|kulith 25, onion 12, oil 5
Matki usal|moth sprouts|Dal & usal|m|katori|150|matki 32, onion 20, coconut 4, oil 6
Moong usal|mugachi sprouts|Dal & usal|m|katori|150|moongw 32, onion 20, coconut 4, oil 6
Chawli usal|lobia|Dal & usal|m|katori|150|chawli 32, onion 20, coconut 4, oil 6
Harbhara usal|chana|Dal & usal|m|katori|150|chana 34, onion 20, coconut 4, oil 6
Vatana usal|peas|Dal & usal|m|katori|150|peasdry 32, onion 20, coconut 6, oil 6
Valache birde|dalimbi usal val|Dal & usal|m|katori|150|val 32, coconut 6, jaggery 3, oil 6
Misal, without pav|kolhapuri puneri tarri|Dal & usal|m|plate|330|matki 40, onion 25, tomato 20, coconut 6, besan 18, oil 26
Misal pav, 2 pav|kolhapuri puneri tarri|Snack|m|plate|420|matki 40, onion 25, tomato 20, coconut 6, besan 18, oil 26, bread 90
Usal pav, 2 pav|vatana|Snack|m|plate|340|peasdry 45, onion 25, coconut 8, oil 9, bread 90
Dahi kadhi|takachi kadhi|Dal & usal|m|katori|150|curd 70, besan 6, oil 3
Panchmel dal|mix dal|Dal & usal||katori|150|toor 8, moong 7, masoor 6, besan 6, oil 5
Dal makhani||Dal & usal||katori|150|uradw 22, rajma 5, tomato 20, butter 7, cream 8
Masoor dal|masur amti|Dal & usal|m|katori|150|masoor 26, onion 10, oil 5
Moong dal|mugachi varan|Dal & usal||katori|150|moong 26, oil 4
Rajma curry||Dal & usal||katori|150|rajma 32, onion 20, tomato 25, oil 6
Chole|chana masala|Dal & usal||katori|150|chana 35, onion 20, tomato 25, oil 8
Sambar||Dal & usal||katori|150|toor 15, shevga 15, pumpkin 20, oil 3
Batata bhaji, dry|potato sabji|Sabji|m|katori|150|potato 135, onion 15, oil 7
Batata rassa|potato curry|Sabji|m|katori|150|potato 90, onion 20, tomato 15, coconut 4, oil 7
Bhendi bhaji|bhindi okra sabji|Sabji|m|katori|150|bhindi 160, onion 20, oil 8
Bharli vangi|bharleli stuffed brinjal|Sabji|m|katori|150|brinjal 120, peanut 12, coconut 5, til 3, onion 15, jaggery 3, oil 9
Vangyache bharit|baingan bharta brinjal|Sabji|m|katori|150|brinjal 160, onion 25, tomato 15, peanut 3, oil 6
Vangi batata rassa|brinjal potato|Sabji|m|katori|150|brinjal 60, potato 50, onion 15, peanut 5, oil 7
Methi bhaji|fenugreek sabji|Sabji|m|katori|150|methi 140, onion 25, moong 8, oil 7
Palak bhaji|spinach dal|Sabji|m|katori|150|spinach 150, besan 8, peanut 3, oil 6
Ambadi bhaji|gogu|Sabji|m|katori|150|ambadi 110, toor 8, rice 5, peanut 4, garlic 4, oil 8
Alu bhaji, patal|alache fadfade colocasia|Sabji|m|katori|150|alu 60, besan 8, peanut 5, coconut 4, jaggery 4, oil 5
Math bhaji|rajgira chawlai leaves|Sabji|m|katori|150|chawlai 160, onion 20, oil 6
Kobi bhaji|cabbage sabji|Sabji|m|katori|150|cabbage 160, besan 5, oil 6
Flower batata bhaji|aloo gobi cauliflower|Sabji|m|katori|150|cauli 95, potato 55, onion 10, oil 7
Gavar bhaji|cluster beans|Sabji|m|katori|150|gavar 140, peanut 5, onion 10, oil 6
Karlyachi bhaji|karela bitter gourd|Sabji|m|katori|150|karela 150, onion 25, jaggery 3, oil 9
Dudhi chana dal|lauki bhopla|Sabji|m|katori|150|dudhi 120, besan 12, oil 5
Dodka bhaji|turai ridge gourd|Sabji|m|katori|150|dodka 160, peanut 5, onion 15, oil 6
Tondli bhaji|ivy gourd|Sabji|m|katori|150|tondli 155, peanut 4, coconut 3, oil 7
Padwal bhaji|snake gourd|Sabji|m|katori|150|padwal 150, besan 8, coconut 3, oil 6
Farasbi bhaji|french beans|Sabji|m|katori|150|beans 145, coconut 4, oil 6
Lal bhoplyachi bhaji|pumpkin kaddu|Sabji|m|katori|150|pumpkin 150, peanut 4, jaggery 3, oil 6
Suran bhaji|yam|Sabji|m|katori|150|suran 135, onion 15, oil 8
Shevgyachi amti|drumstick shevga|Sabji|m|katori|150|shevga 60, toor 12, peanut 5, onion 15, oil 6
Shev bhaji|khandeshi sev|Sabji|m|katori|150|besan 19, onion 25, tomato 20, drycoco 3, oil 20
Patodi rassa|patvadi rassa khandeshi|Sabji|m|katori|150|besan 28, onion 25, drycoco 5, peanut 4, oil 11
Mix veg sabji||Sabji||katori|150|cauli 35, carrot 30, beans 30, peas 20, potato 25, onion 15, oil 8
Aloo matar|batata vatana|Sabji||katori|150|potato 65, peas 35, onion 15, tomato 20, oil 7
Capsicum besan|dhobli mirchi peeth perun|Sabji|m|katori|150|capsicum 120, besan 18, oil 9
Palak paneer||Sabji||katori|150|spinach 100, paneer 45, onion 15, cream 5, oil 7
Matar paneer||Sabji||katori|150|paneer 45, peas 35, onion 20, tomato 30, oil 8
Paneer butter masala|makhani|Sabji||katori|150|paneer 55, tomato 50, onion 15, cashew 6, cream 12, butter 8, oil 3
Kadai paneer||Sabji||katori|150|paneer 55, capsicum 35, onion 25, tomato 30, oil 9
Paneer bhurji||Sabji||katori|150|paneer 85, onion 30, tomato 25, capsicum 10, oil 8
Soya chunks bhaji|soyabean wadi|Sabji|m|katori|150|soya 28, onion 25, tomato 25, oil 7
Chicken rassa|kombdi curry|Chicken & meat|m|katori|150|chT 90, onion 25, coconut 6, oil 9
Chicken sukka|kombdi dry|Chicken & meat|m|katori|150|chT 150, onion 30, drycoco 6, oil 10
Kolhapuri tambda rassa|red|Chicken & meat|m|katori|150|chT 20, onion 10, til 3, drycoco 4, oil 8
Kolhapuri pandhra rassa|white|Chicken & meat|m|katori|150|chT 15, coconut 20, cashew 4, oil 4
Saoji chicken|savji nagpur|Chicken & meat|m|katori|150|chT 95, onion 30, drycoco 6, poppy 2, oil 16
Malvani chicken|kombdi|Chicken & meat|m|katori|150|chT 90, onion 20, coconut 15, oil 9
Butter chicken|murgh makhani|Chicken & meat||katori|150|chT 90, tomato 50, cashew 5, cream 12, butter 8, oil 4
Chicken tikka|kabab tandoori|Chicken & meat||piece|22|chB 27, curd 3, oil 0.8
Chicken 65|fried|Chicken & meat||plate|170|chT 160, maida 15, rice 5, oil 18
Mutton rassa|matan curry|Chicken & meat|m|katori|150|goat 85, onion 25, coconut 6, oil 10
Mutton sukka|matan dry|Chicken & meat|m|katori|150|goat 150, onion 30, drycoco 6, oil 12
Saoji mutton|savji nagpur matan|Chicken & meat|m|katori|150|goat 90, onion 30, drycoco 6, poppy 2, oil 17
Mutton kheema|keema|Chicken & meat|m|katori|150|goat 130, onion 30, peas 10, oil 10
Anda rassa, 1 egg|egg curry|Egg|m|katori|150|egg 50, onion 25, tomato 20, coconut 5, oil 8
Anda bhurji, 2 eggs|egg bhurji|Egg|m|plate|140|egg 100, onion 30, tomato 15, oil 8
Omelette, 2 eggs|amlet|Egg|m|piece|110|egg 100, onion 15, oil 6
Fried egg|half fry|Egg||egg|50|egg 50, oil 5
Bangda fry|mackerel|Fish|m|piece|85|bangda 90, rice 5, oil 9
Surmai fry|king fish|Fish|m|piece|85|surmai 90, rava 5, oil 9
Paplet fry|pomfret|Fish|m|piece|95|pomfret 100, rava 5, oil 9
Bombil fry|bombay duck|Fish|m|piece|45|bombil 60, rava 6, oil 7
Fish curry|machhi kalwan malvani|Fish|m|katori|150|surmai 85, coconut 15, onion 12, oil 7
Kolambi rassa|prawns curry|Fish|m|katori|150|prawn 85, coconut 14, onion 15, oil 7
Kanda poha|pohe kande|Snack|m|plate|200|poha 60, onion 40, peanut 8, oil 9
Upma|uppit rava|Snack|m|plate|200|rava 50, onion 20, peas 10, oil 9
Vada pav|wada|Snack|m|piece|130|bread 50, potato 50, besan 15, peanut 4, oil 9
Batata vada|wada|Snack|m|piece|70|potato 50, besan 15, oil 8
Sabudana vada|sago|Snack|m|piece|55|sago 20, potato 22, peanut 8, oil 7
Pav bhaji, 2 pav||Snack|m|plate|420|bread 90, potato 110, peas 30, cauli 40, capsicum 20, tomato 50, onion 25, butter 22
Dabeli||Snack||piece|130|bread 50, potato 45, peanut 8, sugar 3, butter 7
Kanda bhaji|onion pakora|Snack|m|plate|100|onion 60, besan 35, oil 18
Batata bhaji, fried|potato pakora|Snack|m|plate|100|potato 55, besan 28, oil 16
Mirchi bhaji|chilli pakora|Snack|m|piece|40|chilli 20, besan 12, oil 6
Kothimbir vadi|coriander|Snack|m|piece|30|coriander 10, besan 11, peanut 1, til 0.5, oil 3
Alu vadi|patra colocasia|Snack|m|piece|30|alu 10, besan 10, jaggery 2, til 0.5, oil 3
Dhokla|khaman|Snack||piece|40|besan 13, curd 5, sugar 1.5, oil 1.5
Samosa||Snack||piece|80|maida 22, potato 45, peas 8, oil 12
Kachori||Snack||piece|60|maida 25, moong 10, oil 14
Bhel|bhelpuri|Snack|m|plate|200|murmura 30, besan 10, oil 6, onion 25, potato 40, tomato 20, jaggery 10, peanut 5
Shev puri|sev|Snack|m|plate|180|maida 25, besan 14, potato 50, onion 20, tomato 20, jaggery 8, oil 16
Pani puri|gupchup|Snack||piece|27|rava 3.3, potato 7.5, matki 1.3, jaggery 0.7, oil 1.3
Poha chivda|patal pohe|Snack|m|small bowl|30|poha 18, peanut 4, drycoco 1.5, besan 1.5, oil 5
Farsan / shev|sev mixture|Snack|m|small bowl|30|besan 19, oil 11
Chakli|chakali|Snack|m|piece|20|rice 8, besan 4, urad 1.5, oil 6
Bakarwadi|bhakarwadi|Snack|m|piece|15|maida 4, besan 3.5, drycoco 1.5, til 1, sugar 1.5, oil 3
Shankarpali|shakkarpara|Snack|m|small bowl|30|maida 17, sugar 6, oil 7
Papad, roasted|udid|Snack|m|piece|10|urad 8.5
Papad, fried|udid|Snack|m|piece|13|urad 8.5, oil 3.5
Koshimbir|kakdi salad|Sabji|m|katori|150|cucumber 70, tomato 30, onion 20, curd 25, peanut 5
Raita|dahi|Sabji||katori|150|curd 100, cucumber 40, onion 10
Thecha|mirchi kharda|Chutney|m|teaspoon|8|chilli 5, garlic 1, peanut 1, oil 1
Shengdana chutney|peanut solapuri|Chutney|m|tablespoon|12|peanut 11, garlic 0.5
Lasun khobra chutney|garlic coconut|Chutney|m|tablespoon|10|drycoco 5, peanut 2, garlic 1.5
Coconut chutney|naral olya khobryachi|Chutney||tablespoon|15|coconut 8, besan 1.5, oil 0.5
Mango pickle|kairi loncha achar|Chutney|m|teaspoon|10|rawmango 5, oil 2.5, mustard 0.5
Ukadiche modak|steamed|Sweet|m|piece|50|rice 15, coconut 14, jaggery 12, ghee 1
Talniche modak|fried|Sweet|m|piece|40|atta 13, coconut 11, jaggery 9, oil 5
Shrikhand||Sweet|m|small bowl|100|curd 110, sugar 32
Basundi|rabdi|Sweet|m|katori|150|milk 290, sugar 16, almond 3
Tandlachi kheer|rice payasam|Sweet|m|katori|150|milk 140, rice 9, sugar 15
Shevai kheer|vermicelli semiya|Sweet|m|katori|150|milk 130, shevai 12, sugar 14, ghee 2
Sheera|shira suji halwa|Sweet|m|katori|150|rava 40, sugar 35, ghee 20
Gajar halwa|carrot|Sweet||katori|150|carrot 140, milk 110, sugar 22, ghee 9
Besan ladoo|laddu ladu|Sweet|m|piece|35|besan 14, sugar 12, ghee 9
Rava ladoo|laddu ladu|Sweet|m|piece|35|rava 13, sugar 12, ghee 6, coconut 3
Tilgul ladoo|sesame laddu sankranti|Sweet|m|piece|20|til 9, peanut 3, jaggery 8
Shengdana ladoo|peanut laddu|Sweet|m|piece|25|peanut 14, jaggery 11
Chikki|peanut|Sweet|m|piece|25|peanut 14, jaggery 11
Karanji|gujiya|Sweet|m|piece|35|maida 11, drycoco 7, sugar 7, ghee 2, oil 4
Gulab jamun||Sweet||piece|45|khoa 14, maida 4, sugar 16, oil 4
Jalebi||Sweet|m|small bowl|50|maida 14, sugar 26, oil 7
Chaha with milk and sugar|chai tea|Drink|m|cup|120|milk 50, sugar 8
Chaha without sugar|chai tea|Drink|m|cup|120|milk 50
Milk coffee with sugar||Drink||cup|140|milk 90, sugar 8
Taak|chaas buttermilk mattha|Drink|m|glass|200|curd 60
Lassi, sweet||Drink||glass|200|curd 140, sugar 20
Solkadhi|sol kokum coconut|Drink|m|glass|200|coconut 22
Kokum sarbat|amrit kokam|Drink|m|glass|200|sugar 22
Limbu sarbat|lemon nimbu pani|Drink|m|glass|200|sugar 20, lemon 15
Banana milkshake|shikran keli|Drink|m|glass|270|milk 180, banana 80, sugar 8
"""


def values(key):
    code = ING[key][3]
    if isinstance(code, tuple):
        return code[1:]
    r = ifct[code]
    return float(r[col['enerc']]) / 4.184, float(r[col['protcnt']]), float(r[col['choavldf']]), float(r[col['fatce']])


def food(name, other, group, source, per100, units, **more):
    k, p, c, f = per100
    off = abs(4 * p + 4 * c + 9 * f - k)
    if off > 0.2 * k + 15:
        print('CHECK', name, round(k), 'but its parts give', round(k - off), 'or', round(k + off))
    return {'n': name, 'a': other, 'g': group, 's': source, 'k': round(k, 1), 'p': round(p, 2), 'c': round(c, 2),
            'f': round(f, 2), 'u': units, **more}


foods = []
for line in DISHES.strip().splitlines():
    name, other, group, local, unit, grams, ingredients = line.split('|')
    grams = float(grams)
    parts = [(x.split()[0], float(x.split()[1])) for x in ingredients.split(', ')]
    total = [sum(values(i)[n] * g for i, g in parts) / 100 for n in range(4)]
    fat = sum(g for i, g in parts if i in ('oil', 'ghee', 'butter'))
    if group == 'Drink' or name in ('Shrikhand', 'Basundi'):
        pass  # milk that is boiled down or strained weighs more than the dish
    elif max((g for i, g in parts), default=0) > grams * 1.15:
        print('CHECK weight', name)
    recipe = ', '.join(f"{re.sub(r',.*', '', ING[i][0])} {g:g} g" for i, g in parts)
    foods.append(food(name, other, group, HOME, [t / grams * 100 for t in total],
                      [[unit, 0 if unit == 'katori' else grams]], r=recipe, o=round(fat / grams * 100, 2), m=int(bool(local))))
for key, (name, other, group, code, units) in ING.items():
    foods.append(food(name, other, group, code[0] if isinstance(code, tuple) else IFCT, values(key), units))

names = [f['n'].lower() for f in foods]
assert len(names) == len(set(names)), [n for n in names if names.count(n) > 1]
out = sys.argv[2]
json.dump(foods, open(f'{out}/foods.json', 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
print(len(foods), 'foods,', sum(f.get('m', 0) for f in foods), 'Maharashtrian')
for f in foods:
    if f['s'] == HOME:
        g = f['u'][0][1] or 150
        print(f"{f['n']}: 1 {f['u'][0][0]} {g:g} g = {f['k'] * g / 100:.0f} kcal, {f['p'] * g / 100:.1f} P", end='; ')
print()

if len(sys.argv) > 3:
    sys.path.append(sys.argv[5])
    import openpyxl

    def table(path):
        it = openpyxl.load_workbook(path, read_only=True, data_only=True).worksheets[0].iter_rows(values_only=True)
        top = next(it)
        return [dict(zip(top, r)) for r in it]

    # These recipes count the whole pan of frying oil as eaten.
    fried = {r['recipe_code'] for r in table(sys.argv[4])
             if re.search('fry', f"{r['amount_org']} {r['unit_org']}", re.I)
             and re.search('oil|ghee|fat|vanaspati', str(r['ingredient_name_org']), re.I)}
    dishes, seen = [], set(names)
    for r in table(sys.argv[3]):
        name = ' '.join(str(r['food_name']).split())
        k, p, c, f = (r[x] for x in ('energy_kcal', 'protein_g', 'carb_g', 'fat_g'))
        if (not k or r['food_code'] in fried or r['food_code'] == 'ASC056' or name.lower() in seen
                or abs(4 * p + 4 * c + 9 * f - k) > 0.2 * k + 15 or re.search('infant|premix|shishu', name, re.I)):
            continue
        seen.add(name.lower())
        unit, one = str(r['servings_unit'] or '').strip(), r['unit_serving_energy_kcal']
        dishes.append(food(name, '', 'Textbook dish', BOOK, (k, p, c, f), [[unit, round(one / k * 100)]] if unit and one else []))
    json.dump(dishes, open(f'{out}/dishes.json', 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
    print(len(dishes), 'textbook dishes')
