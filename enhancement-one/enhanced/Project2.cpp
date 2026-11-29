#include <cctype>
#include <cstdlib>
#include <iostream>
#include <limits>
#include <string>
#include <vector>
using namespace std;

struct Client {
    string name;
    int service;
};

vector<Client> clients = {
    {"Bob Jones", 1},
    {"Sarah Davis", 2},
    {"Amy Friendly", 1},
    {"Johnny Smith", 1},
    {"Carol Spears", 2},
};

string username;
int choice = 0;
int changechoice = 0;
int newservice = 0;
int answer = 0;

void resetCin() {
    cin.clear();
    cin.ignore(numeric_limits<streamsize>::max(), '\n');
}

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

// 1: signed in. 3: blank username. 2: anything else.
// The password comes from INVESTMENTS_PASSWORD. It is not stored in this file.
int CheckUserPermissionAccess() {
    string line;
    cout << "Enter your username: \n";
    if (!getline(cin, line)) {
        return 2;
    }
    string nameInput = trim(line);
    if (nameInput.empty()) {
        return 3;
    }
    // Project Two already stops the stored name at 19 characters.
    if (nameInput.size() > 19) {
        nameInput = nameInput.substr(0, 19);
    }
    username = nameInput;

    cout << "Enter your password: \n";
    if (!getline(cin, line)) {
        return 2;
    }
    string entered = trim(line);
    const char* expected = getenv("INVESTMENTS_PASSWORD");
    if (expected == nullptr || expected[0] == '\0' || entered != expected) {
        return 2;
    }
    return 1;
}

void DisplayInfo() {
    cout << "  Client's Name    Service Selected (1 = Brokerage, 2 = Retirement)" << endl;
    for (size_t i = 0; i < clients.size(); i++) {
        cout << (i + 1) << ". " << clients[i].name
             << " selected option " << clients[i].service << endl;
    }
}

void ChangeCustomerChoice() {
    cout << "Enter the number of the client that you wish to change\n";
    if (!(cin >> changechoice) || changechoice < 1 ||
        changechoice > static_cast<int>(clients.size())) {
        resetCin();
        cout << "Enter a client number from 1 to " << clients.size() << ".\n";
        return;
    }
    cout << "Please enter the client's new service choice (1 = Brokerage, 2 = Retirement)\n";
    if (!(cin >> newservice)) {
        resetCin();
        cout << "Enter 1 or 2.\n";
        return;
    }
    if (newservice != 1 && newservice != 2) {
        cout << "Enter 1 or 2.\n";
        return;
    }
    clients[static_cast<size_t>(changechoice - 1)].service = newservice;
}

int main() {
    cout << "Created by Michael Puckett" << endl;
    const char* expected = getenv("INVESTMENTS_PASSWORD");
    if (expected == nullptr || expected[0] == '\0') {
        cout << "Sign-in is not configured.\n";
        return 1;
    }

    cout << "Hello! Welcome to our Investment Company\n";
    int attempts = 0;
    answer = CheckUserPermissionAccess();
    while (answer != 1 && attempts < 2) {
        if (answer == 3)
            cout << "Enter a username.\n";
        else
            cout << "Invalid Password. Please try again\n";
        attempts++;
        answer = CheckUserPermissionAccess();
    }
    if (answer != 1) {
        cout << "Too many attempts.\n";
        return 1;
    }

    while (choice != 3) {
        cout << "What would you like to do?\n";
        cout << "DISPLAY the client list (enter 1)\n";
        cout << "CHANGE a client's choice (enter 2)\n";
        cout << "Exit the program.. (enter 3)\n";
        if (!(cin >> choice)) {
            resetCin();
            cout << "Enter 1, 2, or 3.\n";
            choice = 0;
            continue;
        }
        cout << "You chose " << choice << endl;
        if (choice == 1)
            DisplayInfo();
        else if (choice == 2)
            ChangeCustomerChoice();
        else if (choice != 3)
            cout << "Enter 1, 2, or 3.\n";
    }
    return 0;
}
