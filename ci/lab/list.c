#include <windows.h>
#include <tlhelp32.h>
#include <stdio.h>
int main(void){FILE*f=fopen("C:\\list.txt","a");for(int i=0;i<3;i++){PROCESSENTRY32 p={sizeof p};HANDLE h=CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS,0);BOOL b=Process32First(h,&p);while(b){fprintf(f,"%lu<%lu %s; ",p.th32ProcessID,p.th32ParentProcessID,p.szExeFile);b=Process32Next(h,&p);}fprintf(f,"\n");fflush(f);Sleep(2000);}return 0;}
