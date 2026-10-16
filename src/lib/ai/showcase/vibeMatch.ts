/**
 * Gym vibe match: fictional partner gyms and a transparent matching rule.
 *
 * Each gym has six atmosphere ratings from 0 to 10 (set by hand for the demo;
 * later they would come from the gym's own profile and member reviews). The
 * match score is the average rating on the preferences the user picked,
 * as a percentage. Nothing is inferred about the user.
 */
import { tx, type Text } from './text.ts'

export type VibePref = 'quiet' | 'energy' | 'community' | 'strength' | 'boutique' | 'classes'
export const VIBE_PREFS: VibePref[] = ['quiet', 'energy', 'community', 'strength', 'boutique', 'classes']

export type Crowd = 'quiet' | 'moderate' | 'busy' | 'packed'
export type Noise = 'low' | 'medium' | 'high'

export interface VibeGym {
  id: string
  name: Text
  area: Text
  photo: string
  style: Text
  music: Text
  atmosphere: Text
  noise: Noise
  classEnergy: Text
  facilities: Text[]
  amenities: Text[]
  peak: Text
  offPeak: Text
  /** Crowd level by part of day. */
  crowd: { morning: Crowd; midday: Crowd; evening: Crowd }
  /** Aggregate, self-reported by members; never about an individual. */
  members: Text
  ratings: Record<VibePref, number>
}

const SHOWERS = tx('Showers', 'دُش'), LOCKERS = tx('Lockers', 'خزائن'), PARKING = tx('Parking', 'موقف سيارات'), TOWELS = tx('Towels', 'مناشف')

export const VIBE_GYMS: VibeGym[] = [
  { id: 'forge', name: tx('The Forge', 'ذا فورج'), area: tx('Smouha', 'سموحة'), photo: '/img/explore-gym-top.jpg',
    style: tx('Powerlifting and strength', 'باورليفتنج وقوة'), music: tx('Heavy rock, members\' playlist on Fridays', 'روك صاخب، وقائمة الأعضاء أيام الجمعة'),
    atmosphere: tx('Serious, supportive, chalk everywhere', 'جاد ومشجع، والطباشير في كل مكان'), noise: 'high',
    classEnergy: tx('Few classes; technique clinics', 'حصص قليلة؛ ورش للتقنية'),
    facilities: [tx('8 power racks', '8 حوامل باور'), tx('Deadlift platforms', 'منصات ديدلفت'), tx('Calibrated plates', 'أقراص معايرة')],
    amenities: [SHOWERS, LOCKERS], peak: tx('6 to 9 pm', '6 إلى 9 مساءً'), offPeak: tx('10 am to 2 pm', '10 صباحاً إلى 2 ظهراً'),
    crowd: { morning: 'moderate', midday: 'quiet', evening: 'packed' },
    members: tx('Mostly 20 to 35, about 30% women', 'أغلبهم من 20 إلى 35، ونحو 30% سيدات'),
    ratings: { quiet: 2, energy: 8, community: 7, strength: 10, boutique: 2, classes: 2 } },
  { id: 'still', name: tx('Still Studio', 'ستيل ستوديو'), area: tx('Rushdy', 'رشدي'), photo: '/img/explore-near.jpg',
    style: tx('Pilates and mobility', 'بيلاتس ومرونة'), music: tx('Ambient, low volume', 'موسيقى هادئة بصوت منخفض'),
    atmosphere: tx('Calm, small groups, by appointment', 'هادئ، مجموعات صغيرة، بالحجز'), noise: 'low',
    classEnergy: tx('Slow, instructor led', 'هادئة بقيادة مدرب'), facilities: [tx('6 reformers', '6 أجهزة ريفورمر'), tx('Mobility room', 'غرفة مرونة')],
    amenities: [SHOWERS, TOWELS, tx('Tea bar', 'ركن شاي')], peak: tx('7 to 9 am', '7 إلى 9 صباحاً'), offPeak: tx('1 to 4 pm', '1 إلى 4 عصراً'),
    crowd: { morning: 'busy', midday: 'quiet', evening: 'moderate' }, members: tx('Mostly 25 to 45, about 75% women', 'أغلبهم من 25 إلى 45، ونحو 75% سيدات'),
    ratings: { quiet: 10, energy: 2, community: 5, strength: 2, boutique: 9, classes: 7 } },
  { id: 'pulse', name: tx('Pulse Athletic', 'بالس أثلتيك'), area: tx('Gleem', 'جليم'), photo: '/img/explore-top.jpg',
    style: tx('Conditioning and group training', 'لياقة وتدريب جماعي'), music: tx('Upbeat, loud in class rooms', 'موسيقى حماسية وعالية في قاعات الحصص'),
    atmosphere: tx('Lively, friendly, everyone knows the coaches', 'حيوي وودود، والكل يعرف المدربين'), noise: 'high',
    classEnergy: tx('High: HIIT, spin, boxing', 'عالية: HIIT وسبين وملاكمة'),
    facilities: [tx('2 studios', 'استوديوهان'), tx('Turf lane', 'مسار عشب صناعي'), tx('Rowers and bikes', 'أجهزة تجديف ودراجات')],
    amenities: [SHOWERS, LOCKERS, tx('Smoothie bar', 'ركن عصائر')], peak: tx('5 to 8 pm', '5 إلى 8 مساءً'), offPeak: tx('11 am to 3 pm', '11 صباحاً إلى 3 عصراً'),
    crowd: { morning: 'moderate', midday: 'quiet', evening: 'packed' }, members: tx('Mostly 18 to 30, about 50% women', 'أغلبهم من 18 إلى 30، ونحو 50% سيدات'),
    ratings: { quiet: 1, energy: 10, community: 9, strength: 5, boutique: 4, classes: 10 } },
  { id: 'harbor', name: tx('Harbor Strength Club', 'هاربور سترينث كلوب'), area: tx('Smouha', 'سموحة'), photo: '/img/explore-today.jpg',
    style: tx('General strength and machines', 'قوة عامة وأجهزة'), music: tx('Pop and house, medium volume', 'بوب وهاوس بصوت متوسط'),
    atmosphere: tx('Relaxed, wide floor, mixed levels', 'مريح، مساحة واسعة، مستويات مختلفة'), noise: 'medium',
    classEnergy: tx('A few circuits a week', 'بضع حصص دائرية أسبوعياً'),
    facilities: [tx('Full machine line', 'خط أجهزة كامل'), tx('4 racks', '4 حوامل'), tx('Cardio deck', 'منطقة كارديو')],
    amenities: [SHOWERS, PARKING], peak: tx('6 to 9 pm', '6 إلى 9 مساءً'), offPeak: tx('9 am to 1 pm', '9 صباحاً إلى 1 ظهراً'),
    crowd: { morning: 'quiet', midday: 'quiet', evening: 'busy' }, members: tx('Broad, 18 to 60', 'متنوعون، من 18 إلى 60'),
    ratings: { quiet: 6, energy: 5, community: 5, strength: 7, boutique: 3, classes: 4 } },
  { id: 'loft', name: tx('Loft 22', 'لوفت 22'), area: tx('Kafr Abdo', 'كفر عبده'), photo: '/img/explore-new.jpg',
    style: tx('Boutique strength and conditioning', 'قوة ولياقة بطابع بوتيك'), music: tx('Curated playlists, moderate', 'قوائم مختارة بصوت معتدل'),
    atmosphere: tx('Small, coached, premium', 'صغير، بإشراف مدربين، فاخر'), noise: 'medium',
    classEnergy: tx('Small-group sessions, capped at 8', 'حصص مجموعات صغيرة، 8 كحد أقصى'),
    facilities: [tx('Rig', 'هيكل تدريب'), tx('Dumbbells to 50 kg', 'دمبلز حتى 50 كجم'), tx('Assault bikes', 'دراجات هوائية')],
    amenities: [SHOWERS, TOWELS, LOCKERS, PARKING], peak: tx('7 to 9 am and 6 to 8 pm', '7 إلى 9 صباحاً و6 إلى 8 مساءً'), offPeak: tx('10 am to 4 pm', '10 صباحاً إلى 4 عصراً'),
    crowd: { morning: 'busy', midday: 'quiet', evening: 'busy' }, members: tx('Mostly 28 to 45', 'أغلبهم من 28 إلى 45'),
    ratings: { quiet: 6, energy: 7, community: 8, strength: 7, boutique: 10, classes: 6 } },
  { id: 'corniche', name: tx('Corniche Fitness', 'كورنيش فيتنس'), area: tx('Stanley', 'ستانلي'), photo: '/img/explore-available.jpg',
    style: tx('All-round club with a pool', 'نادٍ متكامل بحمام سباحة'), music: tx('Radio pop', 'بوب إذاعي'),
    atmosphere: tx('Social, families at weekends', 'اجتماعي، وعائلات في العطلات'), noise: 'medium',
    classEnergy: tx('Varied: aqua, yoga, zumba', 'متنوعة: أكوا ويوجا وزومبا'),
    facilities: [tx('Pool', 'حمام سباحة'), tx('Machines', 'أجهزة'), tx('Studio', 'استوديو')],
    amenities: [SHOWERS, tx('Sauna', 'ساونا'), tx('Cafe', 'كافيه'), tx('Kids area', 'منطقة أطفال')],
    peak: tx('5 to 8 pm, weekends', '5 إلى 8 مساءً، والعطلات'), offPeak: tx('10 am to 3 pm weekdays', '10 صباحاً إلى 3 عصراً أيام الأسبوع'),
    crowd: { morning: 'moderate', midday: 'moderate', evening: 'busy' }, members: tx('Broad, many families', 'متنوعون، وعائلات كثيرة'),
    ratings: { quiet: 4, energy: 5, community: 8, strength: 4, boutique: 3, classes: 8 } },
]

export interface VibeMatch {
  gym: VibeGym
  /** 0 to 100, or null when no preference is picked. */
  score: number | null
  /** The two strongest matches among the picked preferences, with their ratings. */
  because: { pref: VibePref; rating: number }[]
  /** The weakest picked preference, if it rates 4 or lower. */
  watchOut: { pref: VibePref; rating: number } | null
  suggestedTime: { text: Text; kind: 'quietest' | 'busiest' | 'default' }
}

export function matchGyms(gyms: VibeGym[], prefs: VibePref[]): VibeMatch[] {
  const out = gyms.map((gym, order) => {
    if (prefs.length === 0) {
      return { order, m: { gym, score: null, because: [], watchOut: null, suggestedTime: { text: gym.offPeak, kind: 'default' as const } } }
    }
    const rated = prefs.map(p => ({ pref: p, rating: gym.ratings[p] })).sort((a, b) => b.rating - a.rating)
    const score = Math.round(rated.reduce((s, x) => s + x.rating, 0) / rated.length * 10)
    const because = rated.filter(x => x.rating >= 7).slice(0, 2)
    const weakest = rated[rated.length - 1]
    const watchOut = weakest.rating <= 4 ? weakest : null
    const suggestedTime = prefs.includes('quiet') ? { text: gym.offPeak, kind: 'quietest' as const }
      : prefs.includes('energy') || prefs.includes('community') ? { text: gym.peak, kind: 'busiest' as const }
      : { text: gym.offPeak, kind: 'default' as const }
    return { order, m: { gym, score, because, watchOut, suggestedTime } }
  })
  return out.sort((a, b) => (b.m.score ?? 0) - (a.m.score ?? 0) || a.order - b.order).map(x => x.m)
}

export interface VibeSource {
  gyms(): VibeGym[]
  match(prefs: VibePref[]): VibeMatch[]
}

export const demoVibeSource: VibeSource = {
  gyms: () => VIBE_GYMS,
  match: prefs => matchGyms(VIBE_GYMS, prefs),
}
