// SNHU Investments client program (CS-410 Project Two), CS-499 Enhancement One.
// Michael Puckett
//
// Sign-in: the program keeps only a salted SHA-256 hash of the password.
// The salt and the hash come from the environment, not from this file:
//   INVESTMENTS_SALT           any text
//   INVESTMENTS_PASSWORD_HASH  64 hex characters, SHA-256 of salt + password
// Make the hash with:  printf '%s%s' "$INVESTMENTS_SALT" 'the password' | shasum -a 256
// Three failed sign-ins lock the program for five minutes. The lock is a file,
// so closing and reopening the program does not reset it.

#include <cctype>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <ctime>
#include <fstream>
#include <iostream>
#include <string>
#include <vector>
#include <termios.h>
#include <unistd.h>
using namespace std;

struct Client {
    string name;
    int service;  // 1 = Brokerage, 2 = Retirement
};

vector<Client> clients = {
    {"Bob Jones", 1},
    {"Sarah Davis", 2},
    {"Amy Friendly", 1},
    {"Johnny Smith", 1},
    {"Carol Spears", 2},
};

const int MAX_ATTEMPTS = 3;
const long LOCKOUT_SECONDS = 300;
const char* LOCK_FILE = ".investments_lockout";
const size_t MAX_USERNAME = 19;  // Project Two already stopped the name at 19.
const size_t MAX_CLIENT_NAME = 40;

string username;

// ---------- SHA-256 (FIPS 180-4), small and self-contained ----------

const uint32_t SHA_K[64] = {
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2};

uint32_t rotr(uint32_t x, int n) { return (x >> n) | (x << (32 - n)); }

// Returns the hash as 64 lowercase hex characters.
string sha256Hex(const string& input) {
    uint32_t h[8] = {0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
                     0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19};

    // Pad: a 1 bit, zeros, then the length in bits as 64 bits.
    vector<uint8_t> data(input.begin(), input.end());
    uint64_t bitLength = static_cast<uint64_t>(data.size()) * 8;
    data.push_back(0x80);
    while (data.size() % 64 != 56) {
        data.push_back(0x00);
    }
    for (int i = 7; i >= 0; i--) {
        data.push_back(static_cast<uint8_t>(bitLength >> (i * 8)));
    }

    for (size_t chunk = 0; chunk < data.size(); chunk += 64) {
        uint32_t w[64];
        for (int i = 0; i < 16; i++) {
            w[i] = (static_cast<uint32_t>(data[chunk + i * 4]) << 24) |
                   (static_cast<uint32_t>(data[chunk + i * 4 + 1]) << 16) |
                   (static_cast<uint32_t>(data[chunk + i * 4 + 2]) << 8) |
                   static_cast<uint32_t>(data[chunk + i * 4 + 3]);
        }
        for (int i = 16; i < 64; i++) {
            uint32_t s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3);
            uint32_t s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16] + s0 + w[i - 7] + s1;
        }
        uint32_t a = h[0], b = h[1], c = h[2], d = h[3];
        uint32_t e = h[4], f = h[5], g = h[6], hh = h[7];
        for (int i = 0; i < 64; i++) {
            uint32_t s1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
            uint32_t ch = (e & f) ^ (~e & g);
            uint32_t t1 = hh + s1 + ch + SHA_K[i] + w[i];
            uint32_t s0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
            uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
            uint32_t t2 = s0 + maj;
            hh = g; g = f; f = e; e = d + t1;
            d = c; c = b; b = a; a = t1 + t2;
        }
        h[0] += a; h[1] += b; h[2] += c; h[3] += d;
        h[4] += e; h[5] += f; h[6] += g; h[7] += hh;
    }

    string hex;
    const char* digits = "0123456789abcdef";
    for (uint32_t word : h) {
        for (int shift = 28; shift >= 0; shift -= 4) {
            hex += digits[(word >> shift) & 0xF];
        }
    }
    return hex;
}

// Compares every character so the time taken does not show where a guess went wrong.
bool sameHash(const string& a, const string& b) {
    if (a.size() != b.size()) {
        return false;
    }
    unsigned char diff = 0;
    for (size_t i = 0; i < a.size(); i++) {
        diff |= static_cast<unsigned char>(a[i] ^ b[i]);
    }
    return diff == 0;
}

// ---------- Input helpers. Every read is a whole line. ----------

string trim(const string& text) {
    size_t start = 0;
    while (start < text.size() &&
           isspace(static_cast<unsigned char>(text[start]))) {
        start++;
    }
    size_t end = text.size();
    while (end > start &&
           isspace(static_cast<unsigned char>(text[end - 1]))) {
        end--;
    }
    return text.substr(start, end - start);
}

// False when input has ended.
bool readLine(string& out) {
    string line;
    if (!getline(cin, line)) {
        return false;
    }
    out = trim(line);
    return true;
}

// Reads a whole number from one line. False for text, a blank line, or end of input.
bool readNumber(int& out) {
    string line;
    if (!readLine(line) || line.empty() || line.size() > 9) {
        return false;
    }
    for (char c : line) {
        if (!isdigit(static_cast<unsigned char>(c))) {
            return false;
        }
    }
    out = stoi(line);
    return true;
}

// Turns off echo while the password is typed, when a person is at the keyboard.
bool readPassword(string& out) {
    bool terminal = isatty(STDIN_FILENO);
    termios oldSettings{};
    if (terminal) {
        tcgetattr(STDIN_FILENO, &oldSettings);
        termios quiet = oldSettings;
        quiet.c_lflag &= ~static_cast<tcflag_t>(ECHO);
        tcsetattr(STDIN_FILENO, TCSANOW, &quiet);
    }
    string line;
    bool ok = static_cast<bool>(getline(cin, line));
    if (terminal) {
        tcsetattr(STDIN_FILENO, TCSANOW, &oldSettings);
        cout << "\n";
    }
    out = line;
    return ok;
}

string lowerCase(const string& text) {
    string lower = text;
    for (char& c : lower) {
        c = static_cast<char>(tolower(static_cast<unsigned char>(c)));
    }
    return lower;
}

// ---------- Lockout ----------

// Seconds left on the lock, or 0 when sign-in is open.
long lockSecondsLeft() {
    ifstream file(LOCK_FILE);
    long lockedAt = 0;
    if (!(file >> lockedAt)) {
        return 0;
    }
    long left = lockedAt + LOCKOUT_SECONDS - static_cast<long>(time(nullptr));
    if (left <= 0) {
        file.close();
        remove(LOCK_FILE);
        return 0;
    }
    return left;
}

void startLockout() {
    ofstream file(LOCK_FILE);
    file << static_cast<long>(time(nullptr)) << "\n";
}

// ---------- Sign-in ----------

// 1: signed in. 3: blank username. 2: anything else.
// Only the salted hash of the entered password is compared. The password is never printed or kept.
int CheckUserPermissionAccess(const string& salt, const string& expectedHash) {
    string line;
    cout << "Enter your username: \n";
    if (!readLine(line)) {
        return 2;
    }
    if (line.empty()) {
        return 3;
    }
    if (line.size() > MAX_USERNAME) {
        line = line.substr(0, MAX_USERNAME);
    }
    username = line;

    cout << "Enter your password: \n";
    string entered;
    if (!readPassword(entered)) {
        return 2;
    }
    string enteredHash = sha256Hex(salt + trim(entered));
    entered.assign(entered.size(), '\0');
    if (!sameHash(enteredHash, expectedHash)) {
        return 2;
    }
    return 1;
}

bool isHexHash(const string& text) {
    if (text.size() != 64) {
        return false;
    }
    for (char c : text) {
        if (!isxdigit(static_cast<unsigned char>(c))) {
            return false;
        }
    }
    return true;
}

// ---------- Client list ----------

void DisplayInfo() {
    cout << "  Client's Name    Service Selected (1 = Brokerage, 2 = Retirement)" << endl;
    if (clients.empty()) {
        cout << "There are no clients.\n";
        return;
    }
    for (size_t i = 0; i < clients.size(); i++) {
        cout << (i + 1) << ". " << clients[i].name
             << " selected option " << clients[i].service << endl;
    }
}

// Asks for a client number and returns its index, or -1 if the number is not on the list.
int askClientIndex(const string& prompt) {
    if (clients.empty()) {
        cout << "There are no clients.\n";
        return -1;
    }
    cout << prompt;
    int number = 0;
    if (!readNumber(number) || number < 1 ||
        number > static_cast<int>(clients.size())) {
        cout << "Enter a client number from 1 to " << clients.size() << ".\n";
        return -1;
    }
    return number - 1;
}

// Asks for 1 or 2. Returns 0 if the answer is anything else.
int askService() {
    cout << "Please enter the client's service choice (1 = Brokerage, 2 = Retirement)\n";
    int service = 0;
    if (!readNumber(service) || (service != 1 && service != 2)) {
        cout << "Enter 1 or 2.\n";
        return 0;
    }
    return service;
}

void ChangeCustomerChoice() {
    int index = askClientIndex("Enter the number of the client that you wish to change\n");
    if (index < 0) {
        return;
    }
    int service = askService();
    if (service == 0) {
        return;
    }
    clients[static_cast<size_t>(index)].service = service;
    cout << clients[static_cast<size_t>(index)].name << " now has option " << service << ".\n";
}

// A name is letters, spaces, hyphens, apostrophes, and periods, and starts with a letter.
bool validClientName(const string& name) {
    if (name.empty() || name.size() > MAX_CLIENT_NAME ||
        !isalpha(static_cast<unsigned char>(name[0]))) {
        return false;
    }
    for (char c : name) {
        unsigned char u = static_cast<unsigned char>(c);
        if (!isalpha(u) && c != ' ' && c != '-' && c != '\'' && c != '.') {
            return false;
        }
    }
    return true;
}

void AddClient() {
    cout << "Enter the new client's name\n";
    string name;
    if (!readLine(name) || !validClientName(name)) {
        cout << "Enter a name up to " << MAX_CLIENT_NAME
             << " characters: letters, spaces, hyphens, apostrophes, or periods.\n";
        return;
    }
    for (const Client& client : clients) {
        if (lowerCase(client.name) == lowerCase(name)) {
            cout << name << " is already a client.\n";
            return;
        }
    }
    int service = askService();
    if (service == 0) {
        return;
    }
    clients.push_back({name, service});
    cout << name << " was added as client " << clients.size() << ".\n";
}

void RemoveClient() {
    int index = askClientIndex("Enter the number of the client that you wish to remove\n");
    if (index < 0) {
        return;
    }
    string name = clients[static_cast<size_t>(index)].name;
    cout << "Remove " << name << "? (y/n)\n";
    string answer;
    if (!readLine(answer) || lowerCase(answer) != "y") {
        cout << name << " was not removed.\n";
        return;
    }
    clients.erase(clients.begin() + index);
    cout << name << " was removed.\n";
}

// Lists every client whose name contains the search text. Capitals do not matter.
void SearchClients() {
    cout << "Enter part of a client's name\n";
    string text;
    if (!readLine(text) || text.empty()) {
        cout << "Enter at least one character.\n";
        return;
    }
    string needle = lowerCase(text);
    int found = 0;
    for (size_t i = 0; i < clients.size(); i++) {
        if (lowerCase(clients[i].name).find(needle) != string::npos) {
            cout << (i + 1) << ". " << clients[i].name
                 << " selected option " << clients[i].service << endl;
            found++;
        }
    }
    if (found == 0) {
        cout << "No client matches \"" << text << "\".\n";
    }
}

int main() {
    cout << "Created by Michael Puckett" << endl;

    const char* saltValue = getenv("INVESTMENTS_SALT");
    const char* hashValue = getenv("INVESTMENTS_PASSWORD_HASH");
    if (saltValue == nullptr || saltValue[0] == '\0' ||
        hashValue == nullptr || !isHexHash(hashValue)) {
        cout << "Sign-in is not configured.\n";
        return 1;
    }
    string salt = saltValue;
    string expectedHash = lowerCase(hashValue);

    long left = lockSecondsLeft();
    if (left > 0) {
        cout << "Sign-in is locked after " << MAX_ATTEMPTS << " failed tries. Try again in "
             << (left + 59) / 60 << " minute(s).\n";
        return 1;
    }

    cout << "Hello! Welcome to our Investment Company\n";
    int answer = 0;
    for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
        answer = CheckUserPermissionAccess(salt, expectedHash);
        if (answer == 1) {
            break;
        }
        if (answer == 3)
            cout << "Enter a username.\n";
        else
            cout << "Invalid Password. Please try again\n";
        int triesLeft = MAX_ATTEMPTS - attempt;
        if (triesLeft > 0)
            cout << triesLeft << (triesLeft == 1 ? " try" : " tries") << " left.\n";
    }
    if (answer != 1) {
        startLockout();
        cout << "Too many failed tries. Sign-in is locked for "
             << LOCKOUT_SECONDS / 60 << " minutes.\n";
        return 1;
    }
    cout << "Welcome, " << username << ".\n";

    int choice = 0;
    while (choice != 6) {
        cout << "What would you like to do?\n";
        cout << "DISPLAY the client list (enter 1)\n";
        cout << "CHANGE a client's choice (enter 2)\n";
        cout << "ADD a client (enter 3)\n";
        cout << "REMOVE a client (enter 4)\n";
        cout << "SEARCH for a client (enter 5)\n";
        cout << "Exit the program.. (enter 6)\n";
        if (!readNumber(choice)) {
            if (!cin) {
                break;  // Input ended.
            }
            cout << "Enter a number from 1 to 6.\n";
            choice = 0;
            continue;
        }
        cout << "You chose " << choice << endl;
        if (choice == 1)
            DisplayInfo();
        else if (choice == 2)
            ChangeCustomerChoice();
        else if (choice == 3)
            AddClient();
        else if (choice == 4)
            RemoveClient();
        else if (choice == 5)
            SearchClients();
        else if (choice != 6)
            cout << "Enter a number from 1 to 6.\n";
    }
    return 0;
}
