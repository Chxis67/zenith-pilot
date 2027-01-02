# Commands

In Discord and in the game with a dot in front, in the terminal without. All of them only work for the owner of the account.
Coordinates are blocks, gaps and lengths are chunks. `.p` is short for `.pilot`.

| Command | What it does |
|---|---|
| `.pilot status` | What it does now, and how it is |
| `.pilot goto <x> <z> [spiral/lanes/circle/straight]` | Goes there, through the nether or the overworld as it thinks best, says why, then does what you choose |
| `.pilot goto <x> <z> <nether/overworld> [spiral/lanes/circle/straight]` | The same, the way you choose |
| `.pilot nether from <blocks>` | From how far it chooses the nether. 15,000 at first |
| `.pilot spiral [gap]` | Spiral from here |
| `.pilot spiral <x> <z> [gap]` | Spiral from another place |
| `.pilot lanes [gap]` | Lanes from here |
| `.pilot lanes here <gap> <length> [north/east/south/west]` | Lanes from here, with length and direction |
| `.pilot lanes <x> <z> [gap] [length] [north/east/south/west]` | Lanes from another place |
| `.pilot box <x1> <z1> <x2> <z2> [gap]` | Searches the area between two corners |
| `.pilot estimate <x1> <z1> <x2> <z2> [gap]` | How long that would take |
| any spiral, lanes, box or estimate, and then `all` | Also searches land that is already searched, for example `.pilot box 0 0 5000 5000 25 all`. `skip` leaves it out |
| `.pilot skip <on/off>` | If new spirals, lanes and boxes leave out land that is already searched. On at first |
| `.pilot skip now <on/off>` | The same for the one it flies now |
| `.pilot skip months <number>` | How long land counts as searched after it was seen first. 12 at first, 0 is for always |
| `.pilot trail` | Follows the trail it is on |
| `.pilot trail <x> <z> <yaw>` | Goes to a trail and follows it that way |
| `.pilot splits` | The ways at splits that it didn't take, and trails it left, closest first, with their numbers. Also those of older trails |
| `.pilot splits follow <number>` | Goes to one of them and follows it. The trail it is on is kept in the same list |
| `.pilot zigzags <leave/follow>` | What to do with trails that go back and forth |
| `.pilot gap <chunks/auto>` | The space between two rounds or lanes |
| `.pilot saved` | The last five spirals, lanes and unfinished boxes that something else replaced, newest first |
| `.pilot continue [number]` | Goes on with one of them where it stopped. What it flies now is kept too |
| `.pilot continue [number] nether` | The same, but it goes there through the nether. Without a number also when it is already on the way back |
| `.pilot height <y>` | How high it flies |
| `.pilot strangers <blocks/off>` | Logs out for a while when someone comes that close |
| `.pilot circle <on/off>` | Flies once around each find that isn't probably natural, and then goes on where it was. On at first |
| `.pilot swap <on/off>` | Saves the elytra with the chestplate, on at first. Off, the elytra wears about 18 durability a minute |
| `.pilot airplace <on/off>` | Builds portals in the air, on at first. Off, it builds them on the ground, where monsters can reach it. Not during a trip or a landing |
| `.pilot remember <on/off>` | Also chooses its way through the nether by land it saw on earlier trips, off at first. Not during a trip |
| `.pilot moments` | The last bad moments it recorded, such as kicks and danger log-outs, and what it was trying to do |
| `.pilot moments <on/off>` | Records them, without coordinates and names. On at first |
| `.pilot pause` and `.pilot resume` | Stops, and goes on with the same task |
| `.pilot logout` | Leaves the server and stays away |
| `.pilot start` | Joins again and goes on |
| `.pilot import` | Takes over a pattern saved by Chxis Tools, a mod that isn't public |
| `.pilot map [blocks across]` or `.pilot map <x> <z> [blocks across]` | A picture of the map |
| `.pilot finds [count]` | The newest finds, with their scores |
| `.pilot finds discord <score>` | Discord hears about finds with this score or more, 0 to 100. 40 at first, 0 is for all. The rest is only in the list of finds and on the website |
| `.pilot suggest` | Good places to search |
| `.pilot nether <x> <z>` | What a trip through the nether would take. It only counts |
| `.pilot updates <minutes, 0 is off>` | How often it writes in Discord |
| `.pilot today` and `.pilot summary <hour/off>` | What the day gave and cost |

Trips through the nether need `.pilot ground on`, which allows landing and building.
